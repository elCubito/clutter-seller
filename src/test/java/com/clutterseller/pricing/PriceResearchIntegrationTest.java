package com.clutterseller.pricing;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.List;
import java.util.UUID;

import com.clutterseller.ApiClientConfiguration;
import com.clutterseller.TestcontainersConfiguration;
import com.clutterseller.item.Drafts;
import com.clutterseller.item.FailureReason;
import com.clutterseller.item.GenerationService;
import com.clutterseller.item.ItemService;
import com.clutterseller.photo.TestImages;
import com.clutterseller.pricing.PriceResearchService.PriceJob;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

@SpringBootTest
@AutoConfigureMockMvc
@Import({ TestcontainersConfiguration.class, ApiClientConfiguration.class })
class PriceResearchIntegrationTest {

	private static final Offer CHEAP = new Offer("Kurtka", new BigDecimal("60"), "Dobry", "OLX", "https://example.com/1");

	private static final Offer EXPENSIVE = new Offer("Kurtka 2", new BigDecimal("80.5"), null, "Vinted",
			"https://example.com/2");

	@Autowired
	private MockMvcTester mvc;

	@Autowired
	private PriceResearchService prices;

	@Autowired
	private GenerationService generation;

	@Autowired
	private ItemService itemService;

	private UUID itemId;

	@BeforeEach
	void createItemWithDraft() {
		itemService.findAll().forEach(item -> itemService.delete(item.id()));
		itemId = createItem();
		generation.startNext();
		generation.complete(itemId, Drafts.JACKET);
	}

	@Test
	void showsStatisticsOfFoundOffers() {
		assertThat(prices.next()).contains(new PriceJob(itemId, Drafts.JACKET));

		prices.complete(itemId, List.of(EXPENSIVE, CHEAP));

		assertThat(prices.next()).isEmpty();
		assertThat(mvc.get().uri("/api/items/{id}/prices", itemId)).hasStatusOk().bodyJson().isLenientlyEqualTo("""
				{"status":"DONE","failureReason":null,"suggestedPrice":70,
				 "statistics":{"count":2,"rejected":0,"min":60.00,"max":80.50,"average":70.25,"median":70.25},
				 "offers":[{"title":"Kurtka","price":60,"condition":"Dobry","source":"OLX","url":"https://example.com/1"},
				           {"title":"Kurtka 2","price":80.5,"condition":null}]}
				""");
	}

	@Test
	void nothingFoundIsAlsoAResult() {
		prices.complete(itemId, List.of());

		PriceDetails details = prices.find(itemId).orElseThrow();

		assertThat(details.status()).isEqualTo(PriceResearchStatus.DONE);
		assertThat(details.statistics()).isNull();
		assertThat(details.suggestedPrice()).isNull();
	}

	@Test
	void hasNoContentBeforeFirstDraft() {
		assertThat(mvc.get().uri("/api/items/{id}/prices", createItem())).hasStatus(HttpStatus.NO_CONTENT);
	}

	@Test
	void refusesItemWithoutDraftOrMissingItem() {
		assertThat(mvc.post().uri("/api/items/{id}/prices", createItem())).hasStatus(HttpStatus.CONFLICT);
		assertThat(mvc.post().uri("/api/items/{id}/prices", UUID.randomUUID())).hasStatus(HttpStatus.NOT_FOUND);
	}

	@Test
	void newDraftDropsOffersFoundForThePreviousOne() {
		prices.complete(itemId, List.of(CHEAP));
		generation.request(itemId);
		generation.startNext();
		generation.complete(itemId, Drafts.JACKET);

		PriceDetails details = prices.find(itemId).orElseThrow();

		assertThat(details.status()).isEqualTo(PriceResearchStatus.PENDING);
		assertThat(details.offers()).isEmpty();
	}

	@Test
	void failedRepetitionKeepsEarlierOffers() {
		prices.complete(itemId, List.of(CHEAP));
		assertThat(mvc.post().uri("/api/items/{id}/prices", itemId)).hasStatus(HttpStatus.ACCEPTED);
		prices.fail(itemId, FailureReason.TIMEOUT);

		PriceDetails details = prices.find(itemId).orElseThrow();

		assertThat(details.failureReason()).isEqualTo(FailureReason.TIMEOUT);
		assertThat(details.offers()).containsExactly(CHEAP);
	}

	@Test
	void retriesOnlyAfterUsageLimit() {
		prices.fail(itemId, FailureReason.UNAVAILABLE);
		prices.retryRateLimited(Duration.ZERO);
		assertThat(prices.next()).isEmpty();

		prices.fail(itemId, FailureReason.RATE_LIMITED);
		prices.retryRateLimited(Duration.ofHours(1));
		assertThat(prices.next()).isEmpty();
		prices.retryRateLimited(Duration.ZERO);
		assertThat(prices.next()).isPresent();
	}

	@Test
	void disappearsWithTheItem() {
		itemService.delete(itemId);

		assertThat(prices.next()).isEmpty();
		prices.complete(itemId, List.of(CHEAP));
		assertThat(prices.find(itemId)).isEmpty();
	}

	private UUID createItem() {
		return itemService.create(null, List.of(new ByteArrayResource(TestImages.jpeg(20, 10)))).id();
	}

}
