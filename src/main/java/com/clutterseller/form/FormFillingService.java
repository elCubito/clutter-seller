package com.clutterseller.form;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.stream.Stream;

import com.clutterseller.ai.AiException;
import com.clutterseller.ai.FormFiller;
import com.clutterseller.ai.ListingForm;
import com.clutterseller.export.ExportPayload;
import com.clutterseller.export.ExportService;
import com.clutterseller.form.FormFillingException.Reason;
import com.clutterseller.item.FailureReason;
import com.clutterseller.item.ItemService;
import com.clutterseller.item.Marketplace;
import com.clutterseller.item.MarketplaceProperties;
import com.clutterseller.photo.PhotoService;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * Fills in one form at a time. It does not wait for the queue of the other AI work, because the owner sits in front of
 * the browser. The state is kept only in memory: after a restart there is no run to follow any more.
 */
@Service
class FormFillingService {

	private static final Logger log = LoggerFactory.getLogger(FormFillingService.class);

	/** Enough for a listing, and all photos of a form fit into the 10 MB that the browser takes at once. */
	private static final int PHOTO_MAX_DIMENSION = 1600;

	private final FormFiller filler;

	private final ExportService exportService;

	private final ItemService itemService;

	private final PhotoService photoService;

	private final MarketplaceProperties marketplaces;

	private final FormProperties properties;

	private final Map<Key, Run> runs = new ConcurrentHashMap<>();

	private final ExecutorService executor = Executors.newSingleThreadExecutor(
			Thread.ofPlatform().name("form-filling").factory());

	FormFillingService(FormFiller filler, ExportService exportService, ItemService itemService,
			PhotoService photoService, MarketplaceProperties marketplaces, FormProperties properties) {
		this.filler = filler;
		this.exportService = exportService;
		this.itemService = itemService;
		this.photoService = photoService;
		this.marketplaces = marketplaces;
		this.properties = properties;
	}

	/**
	 * @throws com.clutterseller.export.NotPendingException when the item does not wait to be listed there
	 */
	FormFilling find(UUID itemId, Marketplace marketplace) {
		ExportPayload current = exportService.payload(itemId, marketplace);
		Run run = runs.get(new Key(itemId, marketplace));
		if (run == null) {
			return FormFilling.none(properties.supports(marketplace));
		}
		boolean filled = run.filling().status() == FormFilling.Status.FILLED;
		return filled && !run.payload().equals(current) ? FormFilling.of(FormFilling.Status.OUTDATED, List.of())
				: run.filling();
	}

	/** Starts filling in and returns at once. */
	synchronized void start(UUID itemId, Marketplace marketplace) {
		if (!properties.supports(marketplace)) {
			throw new FormFillingException(Reason.FORMS_UNSUPPORTED, "Cannot fill in the form of " + marketplace);
		}
		if (runs.values().stream().anyMatch(run -> run.filling().status() == FormFilling.Status.RUNNING)) {
			throw new FormFillingException(Reason.FORMS_BUSY, "Another form is being filled in");
		}
		ExportPayload payload = exportService.payload(itemId, marketplace);
		requireAcceptedLength(payload);
		ListingForm form = toForm(payload);
		Key key = new Key(itemId, marketplace);
		runs.put(key, new Run(payload, FormFilling.of(FormFilling.Status.RUNNING, List.of())));
		try {
			executor.execute(() -> runs.put(key, new Run(payload, fill(itemId, form))));
		}
		catch (RejectedExecutionException e) {
			runs.remove(key);
			throw e;
		}
	}

	private void requireAcceptedLength(ExportPayload payload) {
		MarketplaceProperties.Form form = marketplaces.form(payload.marketplace());
		if (payload.title().length() < form.titleMinLength()
				|| payload.description().length() < form.descriptionMinLength()) {
			throw new FormFillingException(Reason.TEXT_TOO_SHORT,
					"%s needs a title of at least %d and a description of at least %d characters".formatted(
							payload.marketplace(), form.titleMinLength(), form.descriptionMinLength()));
		}
	}

	private ListingForm toForm(ExportPayload payload) {
		Map<String, String> attributes = new LinkedHashMap<>();
		payload.attributes().forEach(attribute -> attributes.put(attribute.label(), attribute.value()));
		List<List<String>> categories = Stream
				.concat(Stream.of(payload.categoryPath()), payload.categoryAlternatives().stream())
				.filter(path -> !path.isEmpty())
				.toList();
		List<byte[]> photos = itemService.get(payload.itemId()).photos().stream()
				.map(photo -> photoService.loadScaled(payload.itemId(), photo.id(), PHOTO_MAX_DIMENSION))
				.toList();
		return new ListingForm(payload.marketplace(), properties.addresses().get(payload.marketplace()),
				payload.title(), payload.description(), payload.price(), payload.condition(), attributes, categories,
				photos);
	}

	private FormFilling fill(UUID itemId, ListingForm form) {
		log.info("Filling in the {} form for item {}", form.marketplace(), itemId);
		try {
			FormFiller.Result result = filler.fill(form);
			log.info("Form for item {}: {}", itemId, result.outcome());
			return FormFilling.of(FormFilling.Status.valueOf(result.outcome().name()), result.toCheck());
		}
		catch (AiException e) {
			log.warn("Filling in the form for item {} failed: {}", itemId, e.getMessage(), e.getCause());
			return FormFilling.failed(e.reason());
		}
		catch (RuntimeException e) {
			log.error("Filling in the form for item {} failed unexpectedly", itemId, e);
			return FormFilling.failed(FailureReason.UNAVAILABLE);
		}
	}

	/** Interrupts a run, which also ends its process. */
	@PreDestroy
	void stop() {
		executor.shutdownNow();
	}

	/** @param payload what the form was filled in with */
	private record Run(ExportPayload payload, FormFilling filling) {
	}

	private record Key(UUID itemId, Marketplace marketplace) {
	}

}
