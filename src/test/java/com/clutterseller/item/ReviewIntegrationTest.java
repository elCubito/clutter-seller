package com.clutterseller.item;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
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
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import tools.jackson.databind.json.JsonMapper;

/**
 * The way of an item from the review to the marketplaces, through the REST API.
 */
@SpringBootTest(properties = "clutter.marketplaces.olx.title-max-length=12")
@AutoConfigureMockMvc
@Import({ TestcontainersConfiguration.class, ApiClientConfiguration.class })
class ReviewIntegrationTest {

	private static final String OLX_LINK = "{\"url\":\"https://www.olx.pl/d/oferta/kurtka-ID1.html\"}";

	@Autowired
	private MockMvcTester mvc;

	@Autowired
	private ItemService itemService;

	@Autowired
	private GenerationService generation;

	private UUID id;

	@BeforeEach
	void createReviewedItem() {
		itemService.findAll().forEach(item -> itemService.delete(item.id()));
		id = createReadyItem();
	}

	@Test
	void storesEditedDraftAndPrice() {
		assertThat(edit(id, "\"49.99\"")).hasStatusOk()
				.bodyJson().extractingPath("$.version").convertTo(Long.class)
				.satisfies(version -> assertThat(version).isEqualTo(itemService.get(id).version()));

		ItemDetails item = itemService.get(id);
		assertThat(item.price()).isEqualTo("49.99");
		assertThat(item.draft()).isEqualTo(Drafts.JACKET);
		assertThat(item.status()).isEqualTo(ItemStatus.READY_FOR_REVIEW);
	}

	@ParameterizedTest
	@CsvSource({ "0", "-5", "10.999", "123456789" })
	void rejectsInvalidPrice(String price) {
		assertThat(edit(id, price)).hasStatus(HttpStatus.BAD_REQUEST);
	}

	@Test
	void rejectsDraftWithoutTitle() {
		String draft = JsonMapper.shared().writeValueAsString(Drafts.JACKET).replace(Drafts.JACKET.title(), " ");

		assertThat(send("PUT", "/api/items/" + id + "/draft", "{\"version\":" + itemService.get(id).version() + ",\"draft\":" + draft + ",\"price\":10}"))
				.hasStatus(HttpStatus.BAD_REQUEST);
	}

	@Test
	void approvalNeedsPriceAndMarketplace() {
		assertThat(approve(id, "\"OLX\"")).hasStatus(HttpStatus.BAD_REQUEST);
		edit(id, "10");
		assertThat(approve(id, "")).hasStatus(HttpStatus.BAD_REQUEST);
		assertThat(approve(id, "\"OLX\"")).hasStatus(HttpStatus.NO_CONTENT);
	}

	@Test
	void approvedItemHasToBeReopenedForEditing() {
		edit(id, "10");
		approve(id, "\"OLX\"");
		assertThat(edit(id, "20")).hasStatus(HttpStatus.CONFLICT);

		assertThat(mvc.delete().uri("/api/items/{id}/approval", id)).hasStatus(HttpStatus.NO_CONTENT);

		assertThat(edit(id, "20")).hasStatusOk();
	}

	@Test
	void doesNotOverwriteChangesMadeSinceTheFormWasOpened() {
		long opened = itemService.get(id).version();
		assertThat(edit(id, opened, "20")).hasStatusOk();

		assertThat(edit(id, opened, "30")).hasStatus(HttpStatus.CONFLICT);

		assertThat(itemService.get(id).price()).isEqualByComparingTo("20");
	}

	@Test
	void publishingEverywhereMakesItemListed() {
		edit(id, "80");
		approve(id, "\"OLX\"");

		assertThat(publish(id, "olx", OLX_LINK)).hasStatus(HttpStatus.NO_CONTENT);

		assertThat(itemService.get(id).status()).isEqualTo(ItemStatus.LISTED);
		assertThat(publish(id, "olx", OLX_LINK)).hasStatus(HttpStatus.CONFLICT);
	}

	@Test
	void explainsWhatIsWrongWithTheLink() {
		edit(id, "80");
		approve(id, "\"OLX\"");
		assertThat(publish(id, "olx", "{\"url\":\"https://example.com/1\"}")).hasStatus(HttpStatus.BAD_REQUEST)
				.bodyJson().extractingPath("$.reason").isEqualTo("INVALID_URL");
		publish(id, "olx", OLX_LINK);

		UUID other = createReadyItem();
		edit(other, "80");
		approve(other, "\"OLX\"");

		assertThat(publish(other, "olx", OLX_LINK)).hasStatus(HttpStatus.CONFLICT)
				.bodyJson().extractingPath("$.reason").isEqualTo("DUPLICATE_URL");
	}

	@Test
	void tellsLimitsOfMarketplaces() {
		assertThat(mvc.get().uri("/api/marketplaces")).hasStatusOk().bodyJson().isLenientlyEqualTo("""
				[{"marketplace":"OLX","titleMaxLength":12},{"marketplace":"VINTED"}]
				""");
	}

	private UUID createReadyItem() {
		UUID itemId = itemService.create(null, List.of(new ByteArrayResource(TestImages.jpeg(2000, 1000)),
				new ByteArrayResource(TestImages.jpeg(20, 10)))).id();
		generation.startNext();
		generation.complete(itemId, Drafts.JACKET);
		return itemId;
	}

	private MvcTestResult edit(UUID itemId, String price) {
		return edit(itemId, itemService.get(itemId).version(), price);
	}

	private MvcTestResult edit(UUID itemId, long version, String price) {
		return send("PUT", "/api/items/" + itemId + "/draft",
				"{\"version\":" + version + ",\"draft\":" + JsonMapper.shared().writeValueAsString(Drafts.JACKET) + ",\"price\":" + price + "}");
	}

	private MvcTestResult approve(UUID itemId, String marketplaces) {
		return send("POST", "/api/items/" + itemId + "/approval", "{\"marketplaces\":[" + marketplaces + "]}");
	}

	private MvcTestResult publish(UUID itemId, String marketplace, String link) {
		return send("POST", "/api/items/" + itemId + "/listings/" + marketplace + "/publication", link);
	}

	private MvcTestResult send(String method, String path, String json) {
		return mvc.method(HttpMethod.valueOf(method)).uri(path)
				.contentType(MediaType.APPLICATION_JSON).content(json).exchange();
	}

}
