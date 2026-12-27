package com.clutterseller.ai;

import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

import com.clutterseller.item.FailureReason;
import com.clutterseller.item.GenerationService;
import com.clutterseller.item.GenerationService.GenerationJob;
import com.clutterseller.item.ItemNotFoundException;
import com.clutterseller.photo.PhotoService;
import com.clutterseller.photo.PhotoVariant;
import com.clutterseller.pricing.PriceResearchService;
import com.clutterseller.pricing.PriceResearchService.PriceJob;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.core.io.Resource;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Does all work that needs AI, one job at a time because of the usage limits of the subscription. Drafts go before
 * prices, because the owner can do nothing without a draft.
 */
@Component
@ConditionalOnBooleanProperty("clutter.ai.enabled")
class AiWorker {

	private static final Logger log = LoggerFactory.getLogger(AiWorker.class);

	private final GenerationService generationService;

	private final PriceResearchService priceService;

	private final PhotoService photoService;

	private final ListingGenerator generator;

	private final PriceResearcher researcher;

	private final AiProperties properties;

	AiWorker(GenerationService generationService, PriceResearchService priceService, PhotoService photoService,
			ListingGenerator generator, PriceResearcher researcher, AiProperties properties) {
		this.generationService = generationService;
		this.priceService = priceService;
		this.photoService = photoService;
		this.generator = generator;
		this.researcher = researcher;
		this.properties = properties;
	}

	/** A fixed delay counts from the end of the previous run, so runs never overlap. */
	@Scheduled(fixedDelayString = "${clutter.ai.poll-interval}")
	void processNext() {
		generationService.retryRateLimited(properties.rateLimitRetryDelay());
		priceService.retryRateLimited(properties.rateLimitRetryDelay());
		generationService.startNext().ifPresentOrElse(this::generate,
				() -> priceService.next().ifPresent(this::findPrices));
	}

	private void generate(GenerationJob job) {
		boolean ready = run("Draft", job.itemId(), () -> {
			List<Resource> photos = job.photoIds().stream()
					.limit(properties.maxPhotos())
					.map(photoId -> photoService.load(job.itemId(), photoId, PhotoVariant.FULL))
					.toList();
			generationService.complete(job.itemId(), generator.generate(job.note(), photos));
		}, reason -> generationService.fail(job.itemId(), reason));
		if (ready) {
			requestPrices(job.itemId());
		}
	}

	private void requestPrices(UUID itemId) {
		try {
			priceService.request(itemId);
		}
		catch (ItemNotFoundException e) {
			log.info("Item {} was deleted in the meantime", itemId);
		}
	}

	private void findPrices(PriceJob job) {
		run("Price research", job.itemId(),
				() -> priceService.complete(job.itemId(), researcher.findOffers(job.draft())),
				reason -> priceService.fail(job.itemId(), reason));
	}

	/** Returns whether the work succeeded. */
	private static boolean run(String name, UUID itemId, Runnable work, Consumer<FailureReason> onFailure) {
		log.info("{} of item {} started", name, itemId);
		try {
			work.run();
			log.info("{} of item {} is ready", name, itemId);
			return true;
		}
		catch (AiException e) {
			if (Thread.currentThread().isInterrupted()) {
				// The application is shutting down. The job stays in the queue and is taken again after the start.
				log.info("{} of item {} was interrupted", name, itemId);
				return false;
			}
			log.warn("{} of item {} failed: {}", name, itemId, e.getMessage(), e.getCause());
			onFailure.accept(e.reason());
		}
		catch (RuntimeException e) {
			// Without this the job would be picked again right away, using up the subscription in an endless loop.
			log.error("{} of item {} failed unexpectedly", name, itemId, e);
			onFailure.accept(FailureReason.UNAVAILABLE);
		}
		return false;
	}

}
