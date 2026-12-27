package com.clutterseller.item;

import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import com.clutterseller.photo.PhotoDetails;
import com.clutterseller.photo.PhotoService;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Queue of items waiting for AI. The queue is the item status itself, so it survives a restart: an item found in
 * {@code PROCESSING} is either waiting for another attempt or its previous one was interrupted.
 *
 * <p>Supports a single worker that handles one item at a time.
 */
@Service
public class GenerationService {

	private final ItemRepository items;

	private final PhotoService photoService;

	private final ApplicationEventPublisher events;

	private final Clock clock;

	GenerationService(ItemRepository items, PhotoService photoService, ApplicationEventPublisher events, Clock clock) {
		this.items = items;
		this.photoService = photoService;
		this.events = events;
		this.clock = clock;
	}

	/** Work for AI. Photos in display order; the note is null when the owner gave none. */
	public record GenerationJob(UUID itemId, String note, List<UUID> photoIds) {
	}

	/**
	 * Takes the longest waiting item and marks it as being processed.
	 */
	@Transactional
	public Optional<GenerationJob> startNext() {
		return items.findFirstByStatusInOrderByUpdatedAt(Set.of(ItemStatus.NEW, ItemStatus.PROCESSING)).map(item -> {
			if (item.getStatus() == ItemStatus.NEW) {
				item.transitionTo(ItemStatus.PROCESSING, clock.instant());
			}
			List<UUID> photoIds = photoService.findByItem(item.getId()).stream().map(PhotoDetails::id).toList();
			return new GenerationJob(item.getId(), item.getNote().orElse(null), photoIds);
		});
	}

	/** Stores the result; does nothing when the item was deleted in the meantime. */
	@Transactional
	public void complete(UUID itemId, Draft draft) {
		items.findById(itemId).ifPresent(item -> {
			item.completeGeneration(draft, clock.instant());
			events.publishEvent(new DraftGenerated(itemId));
		});
	}

	/** Records a failure; does nothing when the item was deleted in the meantime. */
	@Transactional
	public void fail(UUID itemId, FailureReason reason) {
		items.findById(itemId).ifPresent(item -> item.failGeneration(reason, clock.instant()));
	}

	/**
	 * Queues the item again on the owner's request. The present draft is replaced once the new one is ready.
	 * @throws IllegalStatusTransitionException when the item is already waiting or approved
	 */
	@Transactional
	public void request(UUID itemId) {
		items.findById(itemId)
				.orElseThrow(() -> new ItemNotFoundException(itemId))
				.transitionTo(ItemStatus.PROCESSING, clock.instant());
	}

	/**
	 * Queues again the items that hit a usage limit at least {@code delay} ago.
	 */
	@Transactional
	public void retryRateLimited(Duration delay) {
		items.findByFailureReasonAndUpdatedAtBefore(FailureReason.RATE_LIMITED, clock.instant().minus(delay))
				.forEach(item -> item.transitionTo(ItemStatus.PROCESSING, clock.instant()));
	}

}
