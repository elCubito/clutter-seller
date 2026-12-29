package com.clutterseller.form;

import java.time.Clock;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import com.clutterseller.ai.AiException;
import com.clutterseller.ai.FormFiller;
import com.clutterseller.ai.ListingForm;
import com.clutterseller.form.FormFilling.Status;
import com.clutterseller.form.FormFillingException.Reason;
import com.clutterseller.form.FormOverview.ItemToDecide;
import com.clutterseller.form.FormOverview.Pause;
import com.clutterseller.item.FailureReason;
import com.clutterseller.item.ItemApproved;
import com.clutterseller.item.ItemDetails;
import com.clutterseller.item.ItemService;
import com.clutterseller.item.ItemStatus;
import com.clutterseller.item.ItemSummary;
import com.clutterseller.item.ItemWithdrawn;
import com.clutterseller.item.ListingDropped;
import com.clutterseller.item.ListingPublished;
import com.clutterseller.item.ListingService;
import com.clutterseller.item.ListingStatus;
import com.clutterseller.item.Marketplace;
import com.clutterseller.item.MarketplaceProperties;
import com.clutterseller.photo.PhotoService;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Queue of forms to fill in and publish. They are filled in one at a time, but without waiting for the other AI work.
 * The queue is kept in the database, so the list of forms with remarks for the owner survives a restart.
 *
 * <p>Everything that changes the queue holds the lock of this object. Filling in itself does not.
 */
@Service
class FormFillingService {

	private static final Logger log = LoggerFactory.getLogger(FormFillingService.class);

	/** Enough for a listing, and eight photos fit into the 10 MB that the browser takes at once. */
	private static final int PHOTO_MAX_DIMENSION = 1600;

	private static final String TOO_SHORT = "Tytuł lub opis jest za krótki dla tego serwisu. Popraw go w przedmiocie.";

	private static final Set<ItemStatus> REVIEWED = EnumSet.of(ItemStatus.APPROVED, ItemStatus.LISTED, ItemStatus.SOLD,
			ItemStatus.ARCHIVED);

	private final FormFiller filler;

	private final FormJobRepository jobs;

	private final ItemService itemService;

	private final ListingService listingService;

	private final PhotoService photoService;

	private final MarketplaceProperties marketplaces;

	private final FormProperties properties;

	private final TransactionTemplate transaction;

	private final Clock clock;

	private final ExecutorService executor = Executors.newSingleThreadExecutor(
			Thread.ofPlatform().name("form-filling").factory());

	/** Null when the queue is not paused. */
	private Pause pause;

	/** The form that wanted a login and so paused the queue; null when there is none. */
	private UUID pausedBy;

	/** What is being filled in now, or null. */
	private Work current;

	/** Whether this object itself is recording that an item is listed. */
	private boolean recording;

	private boolean shuttingDown;

	FormFillingService(FormFiller filler, FormJobRepository jobs, ItemService itemService,
			ListingService listingService, PhotoService photoService, MarketplaceProperties marketplaces,
			FormProperties properties, PlatformTransactionManager transactionManager, Clock clock) {
		this.filler = filler;
		this.jobs = jobs;
		this.itemService = itemService;
		this.listingService = listingService;
		this.photoService = photoService;
		this.marketplaces = marketplaces;
		this.properties = properties;
		this.transaction = new TransactionTemplate(transactionManager);
		// The listeners below run after a commit, when the finished transaction is still around.
		this.transaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
		this.clock = clock;
	}

	/**
	 * Forms wait on until the owner says so, because they may not expect the browser to start working. That includes forms
	 * of items that AI still prepares.
	 */
	@EventListener(ApplicationReadyEvent.class)
	synchronized void restore() {
		transaction.executeWithoutResult(status -> {
			jobs.findByStatus(Status.RUNNING).forEach(FormJob::stop);
			if (isAnythingWaiting()) {
				pause = Pause.RESTART;
			}
		});
	}

	/**
	 * @throws FormFillingException when the item neither waits to be listed there nor has just been
	 */
	synchronized FormFilling find(UUID itemId, Marketplace marketplace) {
		ItemDetails item = itemService.get(itemId);
		Optional<FormJob> job = jobs.findByItemIdAndMarketplace(itemId, marketplace);
		String url = job.map(found -> url(item, found)).orElse(null);
		// There is nothing to fill in any more once it is listed.
		FormContent content = url != null ? null : content(item, marketplace);
		Status status = job.map(found -> content == null ? found.getStatus() : found.statusFor(content)).orElse(null);
		return new FormFilling(properties.supports(marketplace), status, url, job.map(FormJob::getFailureReason).orElse(null), job.map(FormJob::getToCheck).orElse(List.of()),
				currentPause() != null);
	}

	synchronized FormOverview overview() {
		List<FormJob> all = jobs.findAllByOrderByRequestedAtAscMarketplaceAsc();
		Map<UUID, ItemDetails> items = all.stream()
				.map(FormJob::getItemId)
				.distinct()
				.map(itemService::get)
				.filter(item -> REVIEWED.contains(item.status()))
				.collect(Collectors.toMap(ItemDetails::id, Function.identity()));
		List<FormOverview.Form> forms = all.stream()
				.flatMap(job -> Stream.ofNullable(items.get(job.getItemId()))
						.filter(item -> FormContent.isPending(item, job.getMarketplace()) || url(item, job) != null
								|| isUnwanted(item, job))
						.map(item -> toForm(item, job)))
				.toList();

		int preparing = 0;
		List<ItemToDecide> toDecide = new ArrayList<>();
		for (ItemSummary item : itemService.findAll()) {
			if (item.wantedMarketplaces().isEmpty()) {
				continue;
			}
			// After a usage limit the application tries again by itself.
			boolean failed = item.status() == ItemStatus.GENERATION_FAILED
					&& item.failureReason() != FailureReason.RATE_LIMITED;
			if (item.approvedAutomatically() && !failed) {
				preparing++;
			}
			else {
				toDecide.add(new ItemToDecide(item.id(), item.title(), item.note(), item.mainPhotoId()));
			}
		}
		List<Marketplace> supported = Stream.of(Marketplace.values()).filter(properties::supports).toList();
		return new FormOverview(supported, currentPause(), preparing, toDecide, forms);
	}

	private FormOverview.Form toForm(ItemDetails item, FormJob job) {
		String url = url(item, job);
		boolean pending = FormContent.isPending(item, job.getMarketplace());
		return new FormOverview.Form(item.id(), item.draft().title(), item.price(), item.photos().getFirst().id(),
				job.getMarketplace(), url, isUnwanted(item, job),
				pending ? job.statusFor(content(item, job.getMarketplace())) : job.getStatus(),
				job.getFailureReason(), job.getToCheck());
	}

	/** Whether nobody would otherwise notice that the item is still online. */
	private static boolean isUnwanted(ItemDetails item, FormJob job) {
		return job.isMaybePublished() && !FormContent.isPending(item, job.getMarketplace())
				&& item.listings().stream().noneMatch(listing -> listing.marketplace() == job.getMarketplace()
						&& listing.status() != ListingStatus.PENDING);
	}

	/** Link of the active listing, or null. */
	private static String url(ItemDetails item, FormJob job) {
		return item.listings().stream()
				.filter(listing -> listing.marketplace() == job.getMarketplace()
						&& listing.status() == ListingStatus.ACTIVE)
				.map(ItemDetails.ListingDetails::url)
				.findFirst()
				.orElse(null);
	}

	/**
	 * Queues a form because the owner has just asked for it. Does nothing when it is already waiting or running.
	 * @param repeat whether the owner has confirmed that an earlier attempt did not publish the item
	 */
	synchronized void start(UUID itemId, Marketplace marketplace, boolean repeat) {
		if (!properties.supports(marketplace)) {
			throw new FormFillingException(Reason.FORMS_UNSUPPORTED, "Cannot fill in the form of " + marketplace);
		}
		FormContent content = content(itemService.get(itemId), marketplace);
		if (!isLongEnough(content, marketplace)) {
			throw new FormFillingException(Reason.TEXT_TOO_SHORT, "The title or description is too short for " + marketplace);
		}
		if (!repeat && jobs.findByItemIdAndMarketplace(itemId, marketplace)
				.filter(job -> !job.isUnfinished() && job.isMaybePublished())
				.isPresent()) {
			throw new FormFillingException(Reason.MAYBE_PUBLISHED,
					"Item " + itemId + " may already be published on " + marketplace);
		}
		transaction.executeWithoutResult(status -> {
			if (!isAnythingWaiting()) {
				// There is nothing else that this could set going unexpectedly.
				unpause();
			}
			queue(itemId, marketplace);
		});
		runNext();
	}

	/** Queues the forms that the owner asked for when sending the photos. */
	@TransactionalEventListener
	synchronized void startWanted(ItemApproved event) {
		List<Marketplace> wanted = event.wanted().stream().filter(properties::supports).sorted().toList();
		if (wanted.isEmpty()) {
			return;
		}
		ItemDetails item = itemService.get(event.itemId());
		transaction.executeWithoutResult(status -> wanted.forEach(marketplace -> {
			FormJob job = queue(item.id(), marketplace);
			if (!isLongEnough(content(item, marketplace), marketplace)) {
				job.finish(Status.FAILED, List.of(TOO_SHORT));
			}
		}));
		runNext();
	}

	/** Whether forms would be filled in without any further click, now or once AI has prepared their items. */
	private boolean isAnythingWaiting() {
		return jobs.existsByStatus(Status.QUEUED)
				|| itemService.findAll().stream().anyMatch(ItemSummary::approvedAutomatically);
	}

	private FormJob queue(UUID itemId, Marketplace marketplace) {
		Optional<FormJob> existing = jobs.findByItemIdAndMarketplace(itemId, marketplace);
		existing.filter(job -> !job.isUnfinished()).ifPresent(job -> job.request(clock.instant()));
		return existing.orElseGet(() -> jobs.save(new FormJob(itemId, marketplace, clock.instant())));
	}

	/**
	 * Takes a form out of the queue or, when it is being filled in, stops that and ends the process. Forgets a form that
	 * only waited for the owner to see it.
	 */
	synchronized void stop(UUID itemId, Marketplace marketplace) {
		ItemDetails item = itemService.get(itemId);
		transaction.executeWithoutResult(status -> jobs.findByItemIdAndMarketplace(itemId, marketplace)
				.filter(job -> url(item, job) != null || isUnwanted(item, job))
				.ifPresent(jobs::delete));
		stopWorking(itemId, marketplace);
	}

	private void stopWorking(UUID itemId, Marketplace marketplace) {
		transaction.executeWithoutResult(status -> jobs.findByItemIdAndMarketplace(itemId, marketplace).ifPresent(job -> {
			switch (job.getStatus()) {
				case QUEUED -> takeOut(job);
				case RUNNING -> job.stop();
				default -> { }
			}
		}));
		interrupt(itemId, marketplace);
	}

	/** What an earlier attempt may have published must not be forgotten. */
	private void takeOut(FormJob job) {
		if (job.isMaybePublished()) {
			job.stop();
		}
		else {
			jobs.delete(job);
		}
	}

	/** The owner has published the item or entered the missing link, so the form is not needed any more. */
	@TransactionalEventListener
	synchronized void forgetPublished(ListingPublished event) {
		if (recording) {
			// The remarks are still to be seen.
			return;
		}
		transaction.executeWithoutResult(
				status -> jobs.findByItemIdAndMarketplace(event.itemId(), event.marketplace()).ifPresent(jobs::delete));
		interrupt(event.itemId(), event.marketplace());
	}

	@TransactionalEventListener
	synchronized void stopWithdrawn(ItemWithdrawn event) {
		for (Marketplace marketplace : Marketplace.values()) {
			stopWorking(event.itemId(), marketplace);
		}
	}

	/** Only a form of which it is not known whether it was published stays, as a warning. */
	@TransactionalEventListener
	synchronized void forgetDropped(ListingDropped event) {
		stopWorking(event.itemId(), event.marketplace());
		transaction.executeWithoutResult(status -> jobs
				.findByItemIdAndMarketplace(event.itemId(), event.marketplace())
				.filter(job -> job.getStatus() == Status.FILLED || !job.isMaybePublished())
				.ifPresent(jobs::delete));
	}

	/** Stops the form that is being filled in and starts no other until {@link #resume}. */
	synchronized void pause() {
		pause = Pause.OWNER;
		pausedBy = null;
		if (current != null) {
			stopWorking(current.itemId(), current.marketplace());
		}
	}

	/**
	 * Goes on with the queue, beginning with the form that paused it by wanting a login. One that failed otherwise may have
	 * been published just before, so only the owner can ask for it again.
	 */
	synchronized void resume() {
		UUID failed = pausedBy;
		unpause();
		if (failed != null) {
			change(failed, job -> {
				if (job.getStatus() == Status.LOGIN_REQUIRED) {
					job.requestAgain();
				}
			});
		}
		runNext();
	}

	private void unpause() {
		pause = null;
		pausedBy = null;
	}

	private synchronized Pause currentPause() {
		return pause;
	}

	private void interrupt(UUID itemId, Marketplace marketplace) {
		if (current != null && current.itemId().equals(itemId) && current.marketplace() == marketplace) {
			log.info("Stopping the {} form of item {}", marketplace, itemId);
			Thread thread = current.thread();
			current = null;
			thread.interrupt();
			runNext();
		}
	}

	private void runNext() {
		if (!shuttingDown) {
			executor.execute(this::fillNext);
		}
	}

	private void fillNext() {
		Work work = takeNext();
		if (work == null) {
			return;
		}
		log.info("Filling in the {} form of item {}", work.marketplace(), work.itemId());
		try {
			FormFiller.Result result = filler.fill(toListingForm(work));
			log.info("The {} form of item {}: {}", work.marketplace(), work.itemId(), result.outcome());
			finish(work, job -> job.finish(Status.valueOf(result.outcome().name()), result.toCheck()),
					result.outcome() == FormFiller.Outcome.LOGIN_REQUIRED ? Pause.LOGIN_REQUIRED : null,
					result.outcome() == FormFiller.Outcome.PUBLISHED ? result.url() : null);
		}
		catch (AiException e) {
			log.warn("Filling in the {} form of item {} failed: {}", work.marketplace(), work.itemId(), e.getMessage(),
					e.getCause());
			finish(work, job -> job.fail(e.reason()), switch (e.reason()) {
				case RATE_LIMITED -> Pause.RATE_LIMITED;
				case UNAVAILABLE -> Pause.UNAVAILABLE;
				case INVALID_OUTPUT, TIMEOUT -> null;
			}, null);
		}
		catch (RuntimeException e) {
			log.error("Filling in the {} form of item {} failed unexpectedly", work.marketplace(), work.itemId(), e);
			finish(work, job -> job.fail(FailureReason.UNAVAILABLE), null, null);
		}
	}

	/** Returns null when there is nothing to do now. */
	private synchronized Work takeNext() {
		if (pause != null || shuttingDown) {
			return null;
		}
		current = transaction.execute(status -> {
			Optional<FormJob> next;
			while ((next = jobs.findFirstByStatusOrderByRequestedAtAscMarketplaceAsc(Status.QUEUED)).isPresent()) {
				FormJob job = next.get();
				ItemDetails item = itemService.get(job.getItemId());
				if (FormContent.isPending(item, job.getMarketplace())) {
					FormContent content = content(item, job.getMarketplace());
					job.start(content.fingerprint());
					return new Work(job.getId(), item.id(), job.getMarketplace(), content, Thread.currentThread());
				}
				// Taken back for editing. The owner can ask again after the next approval.
				takeOut(job);
			}
			return null;
		});
		return current;
	}

	/**
	 * @param newPause null when the queue can go on
	 * @param url of the published listing, or null
	 */
	private synchronized void finish(Work work, Consumer<FormJob> result, Pause newPause, String url) {
		if (current != work) {
			// Stopped in the meantime. The interruption was meant for the work that is over now.
			Thread.interrupted();
			return;
		}
		current = null;
		if (newPause != null) {
			log.warn("The queue of forms is paused: {}", newPause);
			pause = newPause;
			pausedBy = work.jobId();
		}
		try {
			change(work.jobId(), result);
			if (url != null) {
				record(work, url);
			}
		}
		finally {
			runNext();
		}
	}

	/** The address comes from AI, so it can be wrong. Then the owner enters it. */
	private void record(Work work, String url) {
		recording = true;
		try {
			listingService.publish(work.itemId(), work.marketplace(), url);
		}
		catch (RuntimeException e) {
			log.warn("Cannot record the {} listing of item {}: {}", work.marketplace(), work.itemId(), e.getMessage());
			change(work.jobId(), job -> job.addRemark("Nie udało się zapisać odczytanego linku: " + url));
		}
		finally {
			recording = false;
		}
	}

	private void change(UUID jobId, Consumer<FormJob> change) {
		transaction.executeWithoutResult(status -> jobs.findById(jobId).ifPresent(change));
	}

	private FormContent content(ItemDetails item, Marketplace marketplace) {
		return FormContent.of(item, marketplace, marketplaces.form(marketplace));
	}

	private boolean isLongEnough(FormContent content, Marketplace marketplace) {
		MarketplaceProperties.Form form = marketplaces.form(marketplace);
		return content.title().length() >= form.titleMinLength()
				&& content.description().length() >= form.descriptionMinLength();
	}

	private ListingForm toListingForm(Work work) {
		FormContent content = work.content();
		List<byte[]> photos = content.photoIds().stream()
				.map(photoId -> photoService.loadScaled(work.itemId(), photoId, PHOTO_MAX_DIMENSION))
				.toList();
		return new ListingForm(work.marketplace(), properties.addresses().get(work.marketplace()), content.title(),
				content.description(), content.price(), content.condition(), content.packageSize(), content.attributes(),
				content.categories(), photos);
	}

	/** Interrupts the present work, which also ends its process. It is marked as stopped after the next start. */
	@PreDestroy
	void shutDown() {
		synchronized (this) {
			shuttingDown = true;
			current = null;
		}
		executor.shutdownNow();
	}

	/** @param thread the one that fills in the form */
	private record Work(UUID jobId, UUID itemId, Marketplace marketplace, FormContent content, Thread thread) {
	}

}
