package com.clutterseller.item;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.clutterseller.ApiClientConfiguration;
import com.clutterseller.TestcontainersConfiguration;
import com.clutterseller.photo.TestImages;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/**
 * "My listings": what the owner does with listings after publishing them, through the REST API.
 */
@SpringBootTest(properties = { "clutter.expiry-warning-days=5", "clutter.marketplaces.olx.validity-days=30" })
@AutoConfigureMockMvc
@Import({ TestcontainersConfiguration.class, ApiClientConfiguration.class })
class MyListingsIntegrationTest {

	private static final Instant START = Instant.parse("2026-11-01T10:00:00Z");

	@Autowired
	private MockMvcTester mvc;

	@Autowired
	private ItemService itemService;

	@Autowired
	private ListingService listingService;

	@Autowired
	private GenerationService generation;

	@MockitoSpyBean
	private Clock clock;

	private UUID id;

	@BeforeEach
	void listItemEverywhere() {
		itemService.findAll().forEach(item -> itemService.delete(item.id()));
		when(clock.instant()).thenReturn(START);
		id = approve(Drafts.JACKET);
		post(id, "OLX/publication", link("https://www.olx.pl/1"));
		post(id, "VINTED/publication", link("https://www.vinted.pl/1"));
	}

	@Test
	void showsPublishedListings() {
		later(Duration.ofDays(3));

		assertThat(mvc.get().uri("/api/listings?marketplace=OLX")).hasStatusOk().bodyJson().isStrictlyEqualTo("""
				{"counts":{"ACTIVE":1,"TO_CLOSE":0,"CLOSED":0},
				 "listings":[{"itemId":"%s","itemStatus":"LISTED","title":"Kurtka zimowa Zara M","price":80.00,
				   "mainPhotoId":"%s","marketplace":"OLX","view":"ACTIVE","url":"https://www.olx.pl/1",
				   "listedAt":"2026-11-01T10:00:00Z","days":3,"expiry":null,"closedAt":null,"closeReason":null,
				   "soldPrice":null}]}
				""".formatted(id, itemService.get(id).photos().getFirst().id()));
	}

	@Test
	void filtersByTitleIgnoringCase() {
		approve(new Draft("Żółta lampa", "Opis", ItemCondition.GOOD, PackageSize.SMALL, Map.of(), Map.of(), List.of("lampa")));

		assertThat(counts(" ZIMOWA ")).isEqualTo("2 0 0");
		// Not published yet, so it is not a listing.
		assertThat(counts("żółta")).isEqualTo("0 0 0");
	}

	@Test
	void saleLeavesTheOtherListingToBeClosed() {
		later(Duration.ofDays(2));
		assertThat(post(id, "OLX/sale", "{\"price\":75.5}")).hasStatus(HttpStatus.NO_CONTENT);

		assertThat(counts("")).isEqualTo("0 1 1");
		assertThat(mvc.get().uri("/api/listings?view=CLOSED")).bodyJson().isLenientlyEqualTo("""
				{"listings":[{"marketplace":"OLX","itemStatus":"SOLD","closeReason":"SOLD","soldPrice":75.50,"days":2,
				              "closedAt":"2026-11-03T10:00:00Z"}]}""");
		assertThat(mvc.get().uri("/api/listings?view=TO_CLOSE")).bodyJson().isLenientlyEqualTo("""
				{"listings":[{"marketplace":"VINTED","closeReason":null}]}""");
		assertThat(post(id, "VINTED/sale", "{}")).hasStatus(HttpStatus.CONFLICT);

		assertThat(post(id, "VINTED/closure", "{\"reason\":\"WITHDRAWN\"}")).hasStatus(HttpStatus.NO_CONTENT);

		assertThat(counts("")).isEqualTo("0 0 2");
		assertThat(itemService.get(id).status()).isEqualTo(ItemStatus.SOLD);
	}

	@Test
	void saleCanBeUndone() {
		post(id, "OLX/sale", "{}");

		assertThat(mvc.delete().uri("/api/items/{id}/listings/OLX/sale", id)).hasStatus(HttpStatus.NO_CONTENT);

		assertThat(counts("")).isEqualTo("2 0 0");
		assertThat(itemService.get(id).status()).isEqualTo(ItemStatus.LISTED);
	}

	@Test
	void expiredListingCanBeResumedWithNewLink() {
		post(id, "OLX/closure", "{\"reason\":\"EXPIRED\"}");
		later(Duration.ofDays(40));

		assertThat(post(id, "OLX/resumption", link("https://www.olx.pl/2"))).hasStatus(HttpStatus.NO_CONTENT);

		assertThat(mvc.get().uri("/api/listings?marketplace=OLX")).bodyJson().isLenientlyEqualTo("""
				{"listings":[{"url":"https://www.olx.pl/2","listedAt":"2026-12-11T10:00:00Z","days":0,"expiry":null}]}""");
	}

	@ParameterizedTest
	@CsvSource(nullValues = "null", value = { "24, null", "25, SOON", "29, SOON", "30, EXPIRED" })
	void marksListingsAboutToExpireWhereTheValidityIsKnown(int days, String expected) {
		later(Duration.ofDays(days));

		assertThat(mvc.get().uri("/api/listings?marketplace=OLX")).bodyJson()
				.extractingPath("$.listings[0].expiry").isEqualTo(expected);
		assertThat(mvc.get().uri("/api/listings?marketplace=VINTED")).bodyJson()
				.extractingPath("$.listings[0].expiry").isNull();
	}

	@Test
	void linkCanBeCorrectedWhileActive() {
		assertThat(put("OLX/url", link("https://www.olx.pl/9"))).hasStatus(HttpStatus.NO_CONTENT);
		assertThat(put("OLX/url", link("https://www.vinted.pl/9"))).hasStatus(HttpStatus.BAD_REQUEST);
		post(id, "OLX/closure", "{\"reason\":\"EXPIRED\"}");
		assertThat(put("OLX/url", link("https://www.olx.pl/10"))).hasStatus(HttpStatus.CONFLICT);

		assertThat(mvc.get().uri("/api/listings?view=CLOSED")).bodyJson()
				.extractingPath("$.listings[0].url").isEqualTo("https://www.olx.pl/9");
	}

	@Test
	void listingsStayVisibleWhileTheItemIsBeingEdited() {
		mvc.delete().uri("/api/items/{id}/approval", id).exchange();

		assertThat(counts("")).isEqualTo("2 0 0");
	}

	@ParameterizedTest
	@CsvSource(delimiter = '|', value = { "sale | {\"price\":0}", "sale | {\"price\":1.234}",
			"sale | {\"price\":123456789}", "closure | {}", "closure | {\"reason\":\"SOLD\"}", "resumption | {\"url\":\"\"}" })
	void rejectsInvalidData(String action, String body) {
		assertThat(post(id, "OLX/" + action, body)).hasStatus(HttpStatus.BAD_REQUEST);
	}

	private void later(Duration duration) {
		when(clock.instant()).thenReturn(START.plus(duration));
	}

	/** Sizes of the tabs: active, to close, closed. */
	private String counts(String title) {
		Marketplace all = null;
		Map<ListingView, Long> counts = listingService.overview(ListingView.ACTIVE, all, title).counts();
		return counts.get(ListingView.ACTIVE) + " " + counts.get(ListingView.TO_CLOSE) + " "
				+ counts.get(ListingView.CLOSED);
	}

	private UUID approve(Draft draft) {
		UUID itemId = approveOnly(draft);
		itemService.approve(itemId, Set.of(Marketplace.OLX, Marketplace.VINTED));
		return itemId;
	}

	private UUID approveOnly(Draft draft) {
		UUID itemId = itemService.create(null, List.of(new ByteArrayResource(TestImages.jpeg(20, 10)))).id();
		generation.startNext();
		generation.complete(itemId, draft);
		itemService.edit(itemId, itemService.get(itemId).version(), draft, new BigDecimal("80"));
		return itemId;
	}

	private static String link(String url) {
		return "{\"url\":\"" + url + "\"}";
	}

	private MvcTestResult post(UUID itemId, String action, String json) {
		return send(HttpMethod.POST, itemId, action, json);
	}

	private MvcTestResult put(String action, String json) {
		return send(HttpMethod.PUT, id, action, json);
	}

	private MvcTestResult send(HttpMethod method, UUID itemId, String action, String json) {
		return mvc.method(method).uri("/api/items/" + itemId + "/listings/" + action)
				.contentType(MediaType.APPLICATION_JSON).content(json).exchange();
	}

}
