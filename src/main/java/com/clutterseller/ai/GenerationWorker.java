package com.clutterseller.ai;

import java.util.List;

import com.clutterseller.item.Draft;
import com.clutterseller.item.FailureReason;
import com.clutterseller.item.GenerationService;
import com.clutterseller.item.GenerationService.GenerationJob;
import com.clutterseller.photo.PhotoService;
import com.clutterseller.photo.PhotoVariant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.core.io.Resource;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Generates drafts of waiting items, one at a time because of the usage limits of the subscription.
 */
@Component
@ConditionalOnBooleanProperty("clutter.ai.enabled")
class GenerationWorker {

	private static final Logger log = LoggerFactory.getLogger(GenerationWorker.class);

	private final GenerationService generationService;

	private final PhotoService photoService;

	private final ListingGenerator generator;

	private final AiProperties properties;

	GenerationWorker(GenerationService generationService, PhotoService photoService, ListingGenerator generator,
			AiProperties properties) {
		this.generationService = generationService;
		this.photoService = photoService;
		this.generator = generator;
		this.properties = properties;
	}

	/** A fixed delay counts from the end of the previous run, so runs never overlap. */
	@Scheduled(fixedDelayString = "${clutter.ai.poll-interval}")
	void processNext() {
		generationService.retryRateLimited(properties.rateLimitRetryDelay());
		generationService.startNext().ifPresent(this::process);
	}

	private void process(GenerationJob job) {
		log.info("Generating a draft of item {} from {} photos", job.itemId(), job.photoIds().size());
		try {
			List<Resource> photos = job.photoIds().stream()
					.limit(properties.maxPhotos())
					.map(photoId -> photoService.load(job.itemId(), photoId, PhotoVariant.FULL))
					.toList();
			Draft draft = generator.generate(job.note(), photos);
			generationService.complete(job.itemId(), draft);
			log.info("Draft of item {} is ready", job.itemId());
		}
		catch (AiException e) {
			if (Thread.currentThread().isInterrupted()) {
				// The application is shutting down. The item stays in processing and is taken again after the start.
				log.info("Generating a draft of item {} was interrupted", job.itemId());
				return;
			}
			log.warn("Generating a draft of item {} failed: {}", job.itemId(), e.getMessage(), e.getCause());
			generationService.fail(job.itemId(), e.reason());
		}
		catch (RuntimeException e) {
			// Without this the item would be picked again right away, using up the subscription in an endless loop.
			log.error("Generating a draft of item {} failed unexpectedly", job.itemId(), e);
			generationService.fail(job.itemId(), FailureReason.UNAVAILABLE);
		}
	}

}
