package com.clutterseller.form;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import javax.imageio.ImageIO;

import com.clutterseller.ApiClientConfiguration;
import com.clutterseller.TestcontainersConfiguration;
import com.clutterseller.ai.AiException;
import com.clutterseller.ai.FormFiller;
import com.clutterseller.ai.FormFiller.Outcome;
import com.clutterseller.ai.ListingForm;
import com.clutterseller.item.Draft;
import com.clutterseller.item.Drafts;
import com.clutterseller.item.FailureReason;
import com.clutterseller.item.GenerationService;
import com.clutterseller.item.ItemService;
import com.clutterseller.item.ItemStatus;
import com.clutterseller.item.ListingService;
import com.clutterseller.item.Marketplace;
import com.clutterseller.photo.TestImages;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest(properties = "clutter.forms.enabled=true")
@AutoConfigureMockMvc
@Import({ TestcontainersConfiguration.class, ApiClientConfiguration.class })
class FormFillingIntegrationTest {

	@Autowired
	private MockMvcTester mvc;

	@Autowired
	private ItemService itemService;

	@Autowired
	private ListingService listingService;

	@Autowired
	private GenerationService generation;

	@MockitoBean
	private FormFiller filler;

	@BeforeEach
	void deleteItems() {
		itemService.findAll().forEach(item -> itemService.delete(item.id()));
	}

	@Test
	void fillsInTheFormAndTellsWhatToCheck() {
		UUID id = approvedItem(Drafts.JACKET);
		given(filler.fill(any())).willReturn(new FormFiller.Result(Outcome.FILLED, List.of("Sprawdź kategorię.")));
		assertThat(status(id, "olx")).bodyJson().isLenientlyEqualTo("{\"supported\":true,\"status\":null}");

		assertThat(start(id, "olx")).hasStatus(HttpStatus.ACCEPTED);

		await().untilAsserted(() -> assertThat(status(id, "olx")).bodyJson().isLenientlyEqualTo(
				"{\"supported\":true,\"status\":\"FILLED\",\"toCheck\":[\"Sprawdź kategorię.\"]}"));
		ArgumentCaptor<ListingForm> form = ArgumentCaptor.captor();
		verify(filler).fill(form.capture());
		assertThat(form.getValue().address()).hasToString("https://www.olx.pl/adding/");
		assertThat(form.getValue().title()).isEqualTo(Drafts.JACKET.title());
		assertThat(form.getValue().condition()).isEqualTo("Używane");
		assertThat(form.getValue().price()).isEqualByComparingTo("80");
		assertThat(form.getValue().attributes()).containsEntry("Marka", "Zara");
		assertThat(form.getValue().categories()).containsExactly(List.of("Moda", "Ubrania damskie", "Kurtki"),
				List.of("Moda", "Ubrania męskie", "Kurtki"));
		assertThat(form.getValue().photos()).satisfiesExactly(photo -> assertThat(size(photo)).isEqualTo("1600x800"),
				photo -> assertThat(size(photo)).isEqualTo("20x10"));
		// The owner publishes and says so.
		assertThat(itemService.get(id).status()).isEqualTo(ItemStatus.APPROVED);
	}

	@Test
	void fillsInTheFormOfVinted() {
		UUID id = approvedItem(Drafts.JACKET);
		given(filler.fill(any())).willReturn(new FormFiller.Result(Outcome.FILLED, List.of()));

		assertThat(start(id, "vinted")).hasStatus(HttpStatus.ACCEPTED);

		await().untilAsserted(() -> assertThat(status(id, "vinted")).bodyJson().extractingPath("$.status")
				.isEqualTo("FILLED"));
		assertThat(status(id, "olx")).bodyJson().extractingPath("$.status").isNull();
		ArgumentCaptor<ListingForm> form = ArgumentCaptor.captor();
		verify(filler).fill(form.capture());
		assertThat(form.getValue().address()).hasToString("https://www.vinted.pl/items/new");
		assertThat(form.getValue().condition()).isEqualTo("Dobry");
		assertThat(form.getValue().categories()).isEmpty();
	}

	@Test
	void fillsInOneFormAtATime() {
		UUID id = approvedItem(Drafts.JACKET);
		UUID other = approvedItem(Drafts.JACKET);
		CountDownLatch finish = new CountDownLatch(1);
		given(filler.fill(any())).willAnswer(call -> {
			finish.await();
			return new FormFiller.Result(Outcome.LOGIN_REQUIRED, List.of());
		});

		assertThat(start(id, "olx")).hasStatus(HttpStatus.ACCEPTED);
		assertThat(status(id, "olx")).bodyJson().extractingPath("$.status").isEqualTo("RUNNING");
		assertThat(start(other, "olx")).hasStatus(HttpStatus.CONFLICT)
				.bodyJson().extractingPath("$.reason").isEqualTo("FORMS_BUSY");
		finish.countDown();

		await().untilAsserted(() -> assertThat(status(id, "olx")).bodyJson().extractingPath("$.status")
				.isEqualTo("LOGIN_REQUIRED"));
	}

	@Test
	void warnsAboutFormFilledBeforeTheItemWasChanged() {
		UUID id = approvedItem(Drafts.JACKET);
		given(filler.fill(any())).willReturn(new FormFiller.Result(Outcome.FILLED, List.of()));
		start(id, "olx");
		await().untilAsserted(() -> assertThat(status(id, "olx")).bodyJson().extractingPath("$.status")
				.isEqualTo("FILLED"));

		itemService.reopen(id);
		assertThat(status(id, "olx")).hasStatus(HttpStatus.CONFLICT);
		edit(id, Drafts.JACKET, 70);
		itemService.approve(id, Set.of(Marketplace.OLX));

		assertThat(status(id, "olx")).bodyJson().extractingPath("$.status").isEqualTo("OUTDATED");
	}

	@Test
	void canBeStoppedAndStartedAgain() throws InterruptedException {
		UUID id = approvedItem(Drafts.JACKET);
		CountDownLatch started = new CountDownLatch(1);
		CountDownLatch interrupted = new CountDownLatch(1);
		given(filler.fill(any())).willAnswer(call -> waitForInterruption(started, interrupted))
				.willReturn(new FormFiller.Result(Outcome.FILLED, List.of()));
		start(id, "olx");
		assertThat(started.await(5, TimeUnit.SECONDS)).isTrue();

		assertThat(mvc.delete().uri("/api/items/{id}/listings/olx/form", id)).hasStatus(HttpStatus.NO_CONTENT);

		assertThat(status(id, "olx")).bodyJson().extractingPath("$.status").isEqualTo("STOPPED");
		assertThat(interrupted.await(5, TimeUnit.SECONDS)).isTrue();
		assertThat(start(id, "olx")).hasStatus(HttpStatus.ACCEPTED);
		await().untilAsserted(() -> assertThat(status(id, "olx")).bodyJson().extractingPath("$.status")
				.isEqualTo("FILLED"));
	}

	@Test
	void stopsWhenTheItemIsMarkedAsListed() throws InterruptedException {
		UUID id = approvedItem(Drafts.JACKET);
		CountDownLatch started = new CountDownLatch(1);
		CountDownLatch interrupted = new CountDownLatch(1);
		given(filler.fill(any())).willAnswer(call -> waitForInterruption(started, interrupted))
				.willReturn(new FormFiller.Result(Outcome.FILLED, List.of()));
		start(id, "olx");
		assertThat(started.await(5, TimeUnit.SECONDS)).isTrue();

		listingService.publish(id, Marketplace.OLX, "https://www.olx.pl/" + id);

		assertThat(interrupted.await(5, TimeUnit.SECONDS)).isTrue();
		assertThat(start(id, "vinted")).hasStatus(HttpStatus.ACCEPTED);
		await().untilAsserted(() -> assertThat(status(id, "vinted")).bodyJson().extractingPath("$.status")
				.isEqualTo("FILLED"));
	}

	private static FormFiller.Result waitForInterruption(CountDownLatch started, CountDownLatch interrupted) {
		started.countDown();
		try {
			Thread.sleep(30_000);
			throw new IllegalStateException("not interrupted");
		}
		catch (InterruptedException e) {
			interrupted.countDown();
			throw new AiException(FailureReason.UNAVAILABLE, "interrupted");
		}
	}

	@Test
	void canBeTriedAgainAfterFailure() {
		UUID id = approvedItem(Drafts.JACKET);
		given(filler.fill(any())).willThrow(new AiException(FailureReason.RATE_LIMITED, "limit"))
				.willThrow(new IllegalStateException("unexpected"));

		start(id, "olx");
		await().untilAsserted(() -> assertThat(status(id, "olx")).bodyJson()
				.isLenientlyEqualTo("{\"status\":\"FAILED\",\"failureReason\":\"RATE_LIMITED\"}"));

		assertThat(start(id, "olx")).hasStatus(HttpStatus.ACCEPTED);
		await().untilAsserted(() -> assertThat(status(id, "olx")).bodyJson()
				.isLenientlyEqualTo("{\"status\":\"FAILED\",\"failureReason\":\"UNAVAILABLE\"}"));
	}

	@Test
	void refusesWhatCannotBeFilledIn() {
		UUID unreviewed = readyItem(Drafts.JACKET);
		UUID tooShort = approvedItem(new Draft("Kurtka", Drafts.JACKET.description(), Drafts.JACKET.condition(),
				Drafts.JACKET.packageSize(), Drafts.JACKET.attributes(), Drafts.JACKET.categories(),
				Drafts.JACKET.searchPhrases()));

		assertThat(start(unreviewed, "olx")).hasStatus(HttpStatus.CONFLICT);
		assertThat(start(UUID.randomUUID(), "olx")).hasStatus(HttpStatus.NOT_FOUND);
		assertThat(start(tooShort, "olx")).hasStatus(HttpStatus.CONFLICT)
				.bodyJson().extractingPath("$.reason").isEqualTo("TEXT_TOO_SHORT");
		verify(filler, never()).fill(any());
	}

	@Test
	void shortensTextsToTheLimitOfTheMarketplace() {
		String title = "Kurtka zimowa Zara M, granatowa, bardzo ciepła i wygodna";
		UUID id = approvedItem(new Draft(title, Drafts.JACKET.description(), Drafts.JACKET.condition(),
				Drafts.JACKET.packageSize(), Drafts.JACKET.attributes(), Drafts.JACKET.categories(),
				Drafts.JACKET.searchPhrases()));
		given(filler.fill(any())).willReturn(new FormFiller.Result(Outcome.FILLED, List.of()));

		start(id, "vinted");

		await().untilAsserted(() -> assertThat(status(id, "vinted")).bodyJson().extractingPath("$.status")
				.isEqualTo("FILLED"));
		ArgumentCaptor<ListingForm> form = ArgumentCaptor.captor();
		verify(filler).fill(form.capture());
		assertThat(form.getValue().title()).isEqualTo("Kurtka zimowa Zara M, granatowa, bardzo ciepła i");
	}

	@Test
	void refusesMarketplaceWhereTheItemDoesNotWait() {
		UUID id = readyItem(Drafts.JACKET);
		edit(id, Drafts.JACKET, 80);
		itemService.approve(id, Set.of(Marketplace.OLX));

		assertThat(start(id, "vinted")).hasStatus(HttpStatus.CONFLICT)
				.bodyJson().extractingPath("$.reason").isEqualTo("NOT_PENDING");
		assertThat(start(id, "ebay")).hasStatus(HttpStatus.BAD_REQUEST);
		verify(filler, never()).fill(any());
	}

	private static String size(byte[] photo) throws IOException {
		BufferedImage image = ImageIO.read(new ByteArrayInputStream(photo));
		return image.getWidth() + "x" + image.getHeight();
	}

	private UUID readyItem(Draft draft) {
		UUID id = itemService.create(null, List.of(new ByteArrayResource(TestImages.jpeg(2000, 1000)),
				new ByteArrayResource(TestImages.jpeg(20, 10)))).id();
		generation.startNext();
		generation.complete(id, draft);
		return id;
	}

	private UUID approvedItem(Draft draft) {
		UUID id = readyItem(draft);
		edit(id, draft, 80);
		itemService.approve(id, Set.of(Marketplace.OLX, Marketplace.VINTED));
		return id;
	}

	private void edit(UUID id, Draft draft, int price) {
		assertThat(mvc.put().uri("/api/items/{id}/draft", id).contentType("application/json")
				.content("{\"version\":" + itemService.get(id).version() + ",\"draft\":"
						+ JsonMapper.shared().writeValueAsString(draft) + ",\"price\":" + price + "}")
				.exchange()).hasStatusOk();
	}

	private MvcTestResult start(UUID id, String marketplace) {
		return mvc.post().uri("/api/items/{id}/listings/{marketplace}/form", id, marketplace).exchange();
	}

	private MvcTestResult status(UUID id, String marketplace) {
		return mvc.get().uri("/api/items/{id}/listings/{marketplace}/form", id, marketplace).exchange();
	}

}
