package com.clutterseller.form;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.math.BigDecimal;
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
import com.clutterseller.pricing.Offer;
import com.clutterseller.pricing.PriceResearchService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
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

	private static final Offer OFFER = new Offer("Kurtka", new BigDecimal("70"), null, "OLX", "https://example.com/1");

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

	@Autowired
	private PriceResearchService prices;

	@Autowired
	private FormFillingService service;

	@BeforeEach
	void emptyTheQueue() {
		service.pause();
		itemService.findAll().forEach(item -> itemService.delete(item.id()));
		service.resume();
	}

	@Test
	void fillsInTheFormAndTellsWhatToCheck() {
		UUID id = approvedItem(Drafts.JACKET);
		given(filler.fill(any())).willReturn(new FormFiller.Result(Outcome.FILLED, null, List.of("Sprawdź kategorię.")));
		assertThat(status(id, "olx")).bodyJson().isLenientlyEqualTo("{\"supported\":true,\"status\":null}");

		assertThat(start(id, "olx")).hasStatus(HttpStatus.ACCEPTED);

		await().untilAsserted(() -> assertThat(status(id, "olx")).bodyJson().isLenientlyEqualTo(
				"{\"supported\":true,\"status\":\"FILLED\",\"toCheck\":[\"Sprawdź kategorię.\"]}"));
		ArgumentCaptor<ListingForm> form = ArgumentCaptor.captor();
		verify(filler).fill(form.capture());
		assertThat(form.getValue().address()).hasToString("https://www.olx.pl/adding/");
		assertThat(form.getValue().title()).isEqualTo(Drafts.JACKET.title());
		assertThat(form.getValue().condition()).isEqualTo("Używane");
		assertThat(form.getValue().packageSize()).isEqualTo(Drafts.JACKET.packageSize());
		assertThat(form.getValue().price()).isEqualByComparingTo("80");
		assertThat(form.getValue().attributes()).containsEntry("Marka", "Zara");
		assertThat(form.getValue().categories()).containsExactly(List.of("Moda", "Ubrania damskie", "Kurtki"),
				List.of("Moda", "Ubrania męskie", "Kurtki"));
		assertThat(form.getValue().photos()).satisfiesExactly(photo -> assertThat(size(photo)).isEqualTo("1600x800"),
				photo -> assertThat(size(photo)).isEqualTo("20x10"));
		// Not published, so that is left to the owner.
		assertThat(itemService.get(id).status()).isEqualTo(ItemStatus.APPROVED);
	}

	@Test
	void recordsPublishedListingAndKeepsTheRemarksUntilTheyAreSeen() {
		UUID id = approvedItem(Drafts.JACKET);
		String url = "https://www.olx.pl/" + id;
		given(filler.fill(any())).willReturn(new FormFiller.Result(Outcome.PUBLISHED, url, List.of("Sprawdź kategorię.")))
				.willReturn(new FormFiller.Result(Outcome.PUBLISHED, "https://www.vinted.pl/" + id, List.of()));

		start(id, "olx");

		await().untilAsserted(() -> assertThat(status(id, "olx")).bodyJson().isLenientlyEqualTo(
				"{\"status\":\"PUBLISHED\",\"url\":\"%s\",\"toCheck\":[\"Sprawdź kategorię.\"]}".formatted(url)));
		assertThat(itemService.get(id).listings().getFirst().url()).isEqualTo(url);
		assertThat(start(id, "olx")).hasStatus(HttpStatus.CONFLICT);

		start(id, "vinted");
		await().untilAsserted(() -> assertThat(itemService.get(id).status()).isEqualTo(ItemStatus.LISTED));
		assertThat(mvc.get().uri("/api/forms")).bodyJson().isLenientlyEqualTo("""
				{"forms":[{"marketplace":"OLX","status":"PUBLISHED","url":"%s"},
				          {"marketplace":"VINTED","status":"PUBLISHED"}]}
				""".formatted(url));

		assertThat(stop(id, "olx")).hasStatus(HttpStatus.NO_CONTENT);
		assertThat(mvc.get().uri("/api/forms")).bodyJson().extractingPath("$.forms[*].marketplace").asArray()
				.containsExactly("VINTED");
		assertThat(itemService.get(id).status()).isEqualTo(ItemStatus.LISTED);
	}

	@ParameterizedTest
	@NullSource
	@ValueSource(strings = "https://example.com/1")
	void ownerEntersTheLinkThatIsMissing(String url) {
		UUID id = approvedItem(Drafts.JACKET);
		given(filler.fill(any())).willReturn(new FormFiller.Result(Outcome.PUBLISHED, url, List.of()));

		start(id, "olx");

		awaitStatus(id, "olx", "PUBLISHED");
		assertThat(mvc.get().uri("/api/forms")).bodyJson().extractingPath("$.forms[0].url").isNull();
		assertThat(start(id, "olx")).hasStatus(HttpStatus.CONFLICT)
				.bodyJson().extractingPath("$.reason").isEqualTo("MAYBE_PUBLISHED");
		// It must stay known that it is published, or the owner could publish it twice.
		stop(id, "olx");
		itemService.reopen(id);
		itemService.approve(id, Set.of(Marketplace.OLX));
		awaitStatus(id, "olx", "PUBLISHED");

		listingService.publish(id, Marketplace.OLX, "https://www.olx.pl/" + id);

		assertThat(mvc.get().uri("/api/forms")).bodyJson().extractingPath("$.forms").asArray().isEmpty();
	}

	@Test
	void remembersPossiblePublicationWhenTheRepetitionIsCalledOff() {
		UUID id = approvedItem(Drafts.JACKET);
		given(filler.fill(any())).willThrow(new AiException(FailureReason.TIMEOUT, "timeout"));
		start(id, "olx");
		awaitStatus(id, "olx", "FAILED");
		// Otherwise the only form would end the pause.
		wantedItem(Drafts.JACKET);
		service.pause();

		assertThat(repeat(id, "olx")).hasStatus(HttpStatus.ACCEPTED);
		assertThat(status(id, "olx")).bodyJson().extractingPath("$.status").isEqualTo("QUEUED");
		stop(id, "olx");

		assertThat(status(id, "olx")).bodyJson().extractingPath("$.status").isEqualTo("STOPPED");
		assertThat(start(id, "olx")).hasStatus(HttpStatus.CONFLICT);
	}

	@Test
	void ownerGivesUpMarketplace() {
		UUID id = approvedItem(Drafts.JACKET);
		given(filler.fill(any())).willReturn(new FormFiller.Result(Outcome.FILLED, null, List.of()))
				.willThrow(new AiException(FailureReason.TIMEOUT, "timeout"));
		start(id, "vinted");
		awaitStatus(id, "vinted", "FILLED");

		assertThat(drop(id, "VINTED")).hasStatus(HttpStatus.NO_CONTENT);

		assertThat(mvc.get().uri("/api/forms")).bodyJson().extractingPath("$.forms").asArray().isEmpty();
		assertThat(drop(id, "OLX")).hasStatus(HttpStatus.CONFLICT)
				.bodyJson().extractingPath("$.reason").isEqualTo("ONLY_MARKETPLACE");

		assertThat(mvc.put().uri("/api/items/{id}/listings/VINTED", id)).hasStatus(HttpStatus.NO_CONTENT);
		start(id, "vinted");
		awaitStatus(id, "vinted", "FAILED");
		drop(id, "VINTED");
		// It may have been published before the time ran out.
		assertThat(mvc.get().uri("/api/forms")).bodyJson().isLenientlyEqualTo(
				"{\"forms\":[{\"marketplace\":\"VINTED\",\"unwanted\":true}]}");
	}

	private MvcTestResult drop(UUID id, String marketplace) {
		return mvc.delete().uri("/api/items/{id}/listings/{marketplace}", id, marketplace).exchange();
	}

	@Test
	void saleStopsTheOtherFormAndWarnsThatItMayBeOnline() throws InterruptedException {
		UUID id = approvedItem(Drafts.JACKET);
		listingService.publish(id, Marketplace.OLX, "https://www.olx.pl/" + id);
		CountDownLatch started = new CountDownLatch(1);
		CountDownLatch interrupted = new CountDownLatch(1);
		given(filler.fill(any())).willAnswer(call -> waitForInterruption(started, interrupted));
		start(id, "vinted");
		assertThat(started.await(5, TimeUnit.SECONDS)).isTrue();

		listingService.sell(id, Marketplace.OLX, null);

		assertThat(interrupted.await(5, TimeUnit.SECONDS)).isTrue();
		assertThat(mvc.get().uri("/api/forms")).bodyJson().isLenientlyEqualTo(
				"{\"forms\":[{\"marketplace\":\"VINTED\",\"status\":\"STOPPED\",\"unwanted\":true}]}");
		stop(id, "vinted");
		assertThat(mvc.get().uri("/api/forms")).bodyJson().extractingPath("$.forms").asArray().isEmpty();
	}

	@Test
	void resumingDoesNotRepeatFormThatMayHaveBeenPublished() {
		UUID id = approvedItem(Drafts.JACKET);
		given(filler.fill(any())).willThrow(new AiException(FailureReason.RATE_LIMITED, "limit"))
				.willReturn(new FormFiller.Result(Outcome.PUBLISHED, null, List.of()));
		start(id, "olx");
		awaitStatus(id, "olx", "FAILED");
		start(id, "vinted");

		mvc.delete().uri("/api/forms/pause").exchange();

		awaitStatus(id, "vinted", "PUBLISHED");
		assertThat(status(id, "olx")).bodyJson().extractingPath("$.status").isEqualTo("FAILED");
		verify(filler, times(2)).fill(any());
	}

	@Test
	void fillsInTheFormOfVinted() {
		UUID id = approvedItem(Drafts.JACKET);
		given(filler.fill(any())).willReturn(new FormFiller.Result(Outcome.FILLED, null, List.of()));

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
	void fillsInFormsOneAfterAnother() {
		UUID id = approvedItem(Drafts.JACKET);
		UUID other = approvedItem(Drafts.JACKET);
		CountDownLatch finish = new CountDownLatch(1);
		given(filler.fill(any())).willAnswer(call -> {
			finish.await();
			return new FormFiller.Result(Outcome.FILLED, null, List.of());
		});

		assertThat(start(id, "olx")).hasStatus(HttpStatus.ACCEPTED);
		assertThat(start(other, "olx")).hasStatus(HttpStatus.ACCEPTED);
		assertThat(start(other, "olx")).hasStatus(HttpStatus.ACCEPTED);
		assertThat(start(other, "vinted")).hasStatus(HttpStatus.ACCEPTED);
		awaitStatus(id, "olx", "RUNNING");
		awaitStatus(other, "olx", "QUEUED");
		// Taken out of the queue before its turn.
		assertThat(stop(other, "vinted")).hasStatus(HttpStatus.NO_CONTENT);
		assertThat(status(other, "vinted")).bodyJson().extractingPath("$.status").isNull();
		finish.countDown();

		awaitStatus(id, "olx", "FILLED");
		awaitStatus(other, "olx", "FILLED");
		verify(filler, times(2)).fill(any());
		assertThat(mvc.get().uri("/api/forms")).hasStatusOk().bodyJson().isLenientlyEqualTo("""
				{"supported":["OLX","VINTED"],"pause":null,"preparing":0,"toDecide":[],
				 "forms":[{"itemId":"%s","marketplace":"OLX","status":"FILLED","price":80.00},
				          {"itemId":"%s","marketplace":"OLX","status":"FILLED"}]}
				""".formatted(id, other));
	}

	@Test
	void failureThatWouldRepeatPausesTheQueue() {
		UUID id = approvedItem(Drafts.JACKET);
		UUID other = approvedItem(Drafts.JACKET);
		CountDownLatch bothQueued = new CountDownLatch(1);
		given(filler.fill(any())).willAnswer(call -> {
			bothQueued.await();
			return new FormFiller.Result(Outcome.LOGIN_REQUIRED, null, List.of());
		}).willReturn(new FormFiller.Result(Outcome.FILLED, null, List.of()));
		start(id, "olx");
		start(other, "olx");
		bothQueued.countDown();

		awaitStatus(id, "olx", "LOGIN_REQUIRED");
		assertThat(mvc.get().uri("/api/forms")).bodyJson().extractingPath("$.pause").isEqualTo("LOGIN_REQUIRED");
		assertThat(status(other, "olx")).bodyJson().isLenientlyEqualTo("{\"status\":\"QUEUED\",\"paused\":true}");
		// Would set the whole queue going, so it only joins it.
		start(other, "vinted");
		assertThat(status(other, "vinted")).bodyJson().extractingPath("$.status").isEqualTo("QUEUED");

		assertThat(mvc.delete().uri("/api/forms/pause")).hasStatus(HttpStatus.NO_CONTENT);

		awaitStatus(id, "olx", "FILLED");
		awaitStatus(other, "olx", "FILLED");
		awaitStatus(other, "vinted", "FILLED");
	}

	@Test
	void ownerPausesTheQueueAndResumesIt() throws InterruptedException {
		UUID id = approvedItem(Drafts.JACKET);
		CountDownLatch started = new CountDownLatch(1);
		CountDownLatch interrupted = new CountDownLatch(1);
		given(filler.fill(any())).willAnswer(call -> waitForInterruption(started, interrupted))
				.willReturn(new FormFiller.Result(Outcome.FILLED, null, List.of()));
		start(id, "olx");
		start(id, "vinted");
		assertThat(started.await(5, TimeUnit.SECONDS)).isTrue();

		assertThat(mvc.post().uri("/api/forms/pause")).hasStatus(HttpStatus.NO_CONTENT);

		assertThat(interrupted.await(5, TimeUnit.SECONDS)).isTrue();
		assertThat(status(id, "olx")).bodyJson().extractingPath("$.status").isEqualTo("STOPPED");
		assertThat(status(id, "vinted")).bodyJson().extractingPath("$.status").isEqualTo("QUEUED");
		mvc.delete().uri("/api/forms/pause").exchange();
		awaitStatus(id, "vinted", "FILLED");
		assertThat(status(id, "olx")).bodyJson().extractingPath("$.status").isEqualTo("STOPPED");
	}

	@Test
	void waitsForTheOwnerAfterRestart() {
		given(filler.fill(any())).willReturn(new FormFiller.Result(Outcome.FILLED, null, List.of()));
		mvc.post().uri("/api/forms/pause").exchange();
		UUID wanted = wantedItem(Drafts.JACKET);
		prices.complete(wanted, List.of(OFFER));

		service.restore();

		assertThat(mvc.get().uri("/api/forms")).bodyJson().extractingPath("$.pause").isEqualTo("RESTART");
		assertThat(status(wanted, "olx")).bodyJson().extractingPath("$.status").isEqualTo("QUEUED");
		verify(filler, never()).fill(any());
	}

	@Test
	void listsWantedItemWithoutReviewOnceThePriceIsKnown() {
		given(filler.fill(any())).willReturn(new FormFiller.Result(Outcome.FILLED, null, List.of("Sprawdź kategorię.")));
		UUID id = wantedItem(Drafts.JACKET);
		assertThat(mvc.get().uri("/api/forms")).bodyJson()
				.isLenientlyEqualTo("{\"preparing\":1,\"toDecide\":[],\"forms\":[]}");

		prices.complete(id, List.of(OFFER));

		awaitStatus(id, "olx", "FILLED");
		awaitStatus(id, "vinted", "FILLED");
		assertThat(itemService.get(id).status()).isEqualTo(ItemStatus.APPROVED);
		assertThat(itemService.get(id).price()).isEqualByComparingTo("70");
		assertThat(mvc.get().uri("/api/forms")).bodyJson().isLenientlyEqualTo("""
				{"preparing":0,"toDecide":[],"forms":[{"marketplace":"OLX","toCheck":["Sprawdź kategorię."]},
				                                      {"marketplace":"VINTED"}]}
				""");
		// Published, so there is nothing to check any more.
		listingService.publish(id, Marketplace.OLX, "https://www.olx.pl/" + id);
		assertThat(mvc.get().uri("/api/forms")).bodyJson().extractingPath("$.forms.length()").isEqualTo(1);

		// Editing later does not open the forms again by itself.
		itemService.reopen(id);
		edit(id, Drafts.JACKET, 60);
		itemService.approve(id, Set.of(Marketplace.VINTED));
		assertThat(status(id, "vinted")).bodyJson().extractingPath("$.status").isEqualTo("OUTDATED");
		verify(filler, times(2)).fill(any());
	}

	@Test
	void restartAlsoHoldsBackItemsStillBeingPrepared() {
		UUID id = wantedItem(Drafts.JACKET);

		service.restore();
		prices.complete(id, List.of(OFFER));

		assertThat(status(id, "olx")).bodyJson().isLenientlyEqualTo("{\"status\":\"QUEUED\",\"paused\":true}");
		verify(filler, never()).fill(any());
	}

	@Test
	void askingForOneFormDoesNotSetOthersGoing() {
		UUID preparing = wantedItem(Drafts.JACKET);
		UUID id = approvedItem(Drafts.JACKET);
		service.pause();

		start(id, "olx");
		prices.complete(preparing, List.of(OFFER));

		assertThat(status(id, "olx")).bodyJson().isLenientlyEqualTo("{\"status\":\"QUEUED\",\"paused\":true}");
		assertThat(status(preparing, "olx")).bodyJson().extractingPath("$.status").isEqualTo("QUEUED");
		verify(filler, never()).fill(any());
	}

	@ParameterizedTest
	@ValueSource(booleans = { true, false })
	void takingTheItemBackOrDeletingItStopsItsForm(boolean delete) throws InterruptedException {
		UUID id = approvedItem(Drafts.JACKET);
		CountDownLatch started = new CountDownLatch(1);
		CountDownLatch interrupted = new CountDownLatch(1);
		given(filler.fill(any())).willAnswer(call -> waitForInterruption(started, interrupted));
		start(id, "olx");
		start(id, "vinted");
		assertThat(started.await(5, TimeUnit.SECONDS)).isTrue();

		if (delete) {
			itemService.delete(id);
		}
		else {
			itemService.reopen(id);
		}

		assertThat(interrupted.await(5, TimeUnit.SECONDS)).isTrue();
		verify(filler).fill(any());
	}

	@Test
	void ownerCanReviewWantedItemAfterAll() {
		given(filler.fill(any())).willReturn(new FormFiller.Result(Outcome.FILLED, null, List.of()));
		UUID id = wantedItem(Drafts.JACKET);

		assertThat(mvc.delete().uri("/api/items/{id}/automatic-approval", id)).hasStatus(HttpStatus.NO_CONTENT);
		prices.complete(id, List.of(OFFER));

		assertThat(itemService.get(id).status()).isEqualTo(ItemStatus.READY_FOR_REVIEW);
		edit(id, Drafts.JACKET, 60);
		itemService.approve(id, Set.of(Marketplace.OLX, Marketplace.VINTED));
		awaitStatus(id, "vinted", "FILLED");
		assertThat(mvc.delete().uri("/api/items/{id}/automatic-approval", id)).hasStatus(HttpStatus.CONFLICT);
	}

	@Test
	void usageLimitIsNotADecisionOfTheOwner() {
		UUID id = itemService.create(null, Set.of(Marketplace.OLX), List.of(new ByteArrayResource(TestImages.jpeg(20, 10))))
				.id();
		generation.startNext();
		generation.fail(id, FailureReason.RATE_LIMITED);
		UUID noDraft = itemService.create(null, Set.of(Marketplace.OLX),
				List.of(new ByteArrayResource(TestImages.jpeg(20, 10)))).id();
		generation.startNext();
		generation.fail(noDraft, FailureReason.INVALID_OUTPUT);
		UUID noPrice = wantedItem(Drafts.JACKET);
		prices.fail(noPrice, FailureReason.TIMEOUT);

		assertThat(mvc.get().uri("/api/forms")).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.preparing").isEqualTo(1);
			assertThat(json).extractingPath("$.toDecide[*].itemId").asArray()
					.containsExactlyInAnyOrder(noDraft.toString(), noPrice.toString());
		});
	}

	@Test
	void leavesWantedItemToTheOwnerWhenThereIsSomethingToDecide() {
		given(filler.fill(any())).willReturn(new FormFiller.Result(Outcome.FILLED, null, List.of()));
		UUID unknownPrice = wantedItem(Drafts.JACKET);
		prices.complete(unknownPrice, List.of());
		UUID tooShort = wantedItem(withTitle("Kurtka"));
		prices.complete(tooShort, List.of(OFFER));

		assertThat(itemService.get(unknownPrice).status()).isEqualTo(ItemStatus.READY_FOR_REVIEW);
		assertThat(itemService.get(tooShort).status()).isEqualTo(ItemStatus.READY_FOR_REVIEW);
		assertThat(mvc.get().uri("/api/forms")).bodyJson().extractingPath("$.toDecide[*].itemId").asArray()
				.containsExactlyInAnyOrder(unknownPrice.toString(), tooShort.toString());

		edit(unknownPrice, Drafts.JACKET, 50);
		itemService.approve(unknownPrice, Set.of(Marketplace.OLX));
		itemService.approve(tooShortWithPrice(tooShort), Set.of(Marketplace.OLX));

		awaitStatus(unknownPrice, "olx", "FILLED");
		awaitStatus(tooShort, "olx", "FAILED");
		verify(filler, times(1)).fill(any());
	}

	private UUID tooShortWithPrice(UUID id) {
		edit(id, withTitle("Kurtka"), 50);
		return id;
	}

	@Test
	void warnsAboutFormFilledBeforeTheItemWasChanged() {
		UUID id = approvedItem(Drafts.JACKET);
		given(filler.fill(any())).willReturn(new FormFiller.Result(Outcome.FILLED, null, List.of()));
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
				.willReturn(new FormFiller.Result(Outcome.FILLED, null, List.of()));
		start(id, "olx");
		assertThat(started.await(5, TimeUnit.SECONDS)).isTrue();

		assertThat(mvc.delete().uri("/api/items/{id}/listings/olx/form", id)).hasStatus(HttpStatus.NO_CONTENT);

		assertThat(status(id, "olx")).bodyJson().extractingPath("$.status").isEqualTo("STOPPED");
		assertThat(interrupted.await(5, TimeUnit.SECONDS)).isTrue();
		assertThat(repeat(id, "olx")).hasStatus(HttpStatus.ACCEPTED);
		await().untilAsserted(() -> assertThat(status(id, "olx")).bodyJson().extractingPath("$.status")
				.isEqualTo("FILLED"));
	}

	@Test
	void stopsWhenTheItemIsMarkedAsListed() throws InterruptedException {
		UUID id = approvedItem(Drafts.JACKET);
		CountDownLatch started = new CountDownLatch(1);
		CountDownLatch interrupted = new CountDownLatch(1);
		given(filler.fill(any())).willAnswer(call -> waitForInterruption(started, interrupted))
				.willReturn(new FormFiller.Result(Outcome.FILLED, null, List.of()));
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

		assertThat(repeat(id, "olx")).hasStatus(HttpStatus.ACCEPTED);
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
		given(filler.fill(any())).willReturn(new FormFiller.Result(Outcome.FILLED, null, List.of()));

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

	/** Photos sent with both marketplaces chosen; AI has prepared the draft. */
	private UUID wantedItem(Draft draft) {
		UUID id = itemService.create(null, Set.of(Marketplace.OLX, Marketplace.VINTED),
				List.of(new ByteArrayResource(TestImages.jpeg(20, 10)))).id();
		generation.startNext();
		generation.complete(id, draft);
		return id;
	}

	private static Draft withTitle(String title) {
		return new Draft(title, Drafts.JACKET.description(), Drafts.JACKET.condition(), Drafts.JACKET.packageSize(),
				Drafts.JACKET.attributes(), Drafts.JACKET.categories(), Drafts.JACKET.searchPhrases());
	}

	private void awaitStatus(UUID id, String marketplace, String expected) {
		await().untilAsserted(() -> assertThat(status(id, marketplace)).bodyJson().extractingPath("$.status")
				.isEqualTo(expected));
	}

	private MvcTestResult stop(UUID id, String marketplace) {
		return mvc.delete().uri("/api/items/{id}/listings/{marketplace}/form", id, marketplace).exchange();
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

	private MvcTestResult repeat(UUID id, String marketplace) {
		return mvc.post().uri("/api/items/{id}/listings/{marketplace}/form?repeat=true", id, marketplace).exchange();
	}

	private MvcTestResult status(UUID id, String marketplace) {
		return mvc.get().uri("/api/items/{id}/listings/{marketplace}/form", id, marketplace).exchange();
	}

}
