package com.clutterseller.pricing;

import java.time.Clock;
import java.time.Duration;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import com.clutterseller.item.Draft;
import com.clutterseller.item.DraftGenerated;
import com.clutterseller.item.FailureReason;
import com.clutterseller.item.ItemService;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Queue and results of searching for similar offers. The queue is kept in the database, as in
 * {@link com.clutterseller.item.GenerationService}, and supports a single worker.
 *
 * <p>Separate from the item status: the owner can review a draft without waiting for prices.
 */
@Service
public class PriceResearchService {

	private final PriceResearchRepository researches;

	private final ItemService itemService;

	private final Clock clock;

	PriceResearchService(PriceResearchRepository researches, ItemService itemService, Clock clock) {
		this.researches = researches;
		this.itemService = itemService;
		this.clock = clock;
	}

	/** Work for AI. */
	public record PriceJob(UUID itemId, Draft draft) {
	}

	/**
	 * Queues another search for offers similar to an item, on request of the owner.
	 * @throws com.clutterseller.item.ItemNotFoundException when there is no such item
	 * @throws MissingDraftException when it is not known yet what to search for
	 */
	@Transactional
	public void request(UUID itemId) {
		if (itemService.get(itemId).draft() == null) {
			throw new MissingDraftException(itemId);
		}
		researches.findById(itemId).ifPresentOrElse(research -> research.request(clock.instant()),
				() -> researches.save(new PriceResearch(itemId, clock.instant())));
	}

	/** Synchronous, so the search is queued in the same transaction that stores the draft. */
	@EventListener
	@Transactional(propagation = Propagation.MANDATORY)
	public void searchForNewDraft(DraftGenerated event) {
		researches.findById(event.itemId()).ifPresentOrElse(research -> research.restart(clock.instant()),
				() -> researches.save(new PriceResearch(event.itemId(), clock.instant())));
	}

	/** Returns the longest waiting search. It stays in the queue until its result is reported. */
	@Transactional(readOnly = true)
	public Optional<PriceJob> next() {
		return researches.findFirstByStatusOrderByUpdatedAt(PriceResearchStatus.PENDING)
				.map(research -> new PriceJob(research.getItemId(), itemService.get(research.getItemId()).draft()));
	}

	/**
	 * Stores the result; does nothing when the item was deleted in the meantime. This was the last step before an item
	 * can be approved in the name of the owner, if they wanted that.
	 */
	@Transactional
	public void complete(UUID itemId, List<Offer> offers) {
		researches.findById(itemId).ifPresent(research -> {
			research.complete(offers, clock.instant());
			itemService.approveAsWanted(itemId, PriceStatistics.of(offers.stream().map(Offer::price).toList())
					.map(PriceStatistics::suggestedPrice)
					.orElse(null));
		});
	}

	/** Records a failure; does nothing when the item was deleted in the meantime. */
	@Transactional
	public void fail(UUID itemId, FailureReason reason) {
		researches.findById(itemId).ifPresent(research -> research.fail(reason, clock.instant()));
	}

	/** Queues again the searches that hit a usage limit at least {@code delay} ago. */
	@Transactional
	public void retryRateLimited(Duration delay) {
		researches.findByFailureReasonAndUpdatedAtBefore(FailureReason.RATE_LIMITED, clock.instant().minus(delay))
				.forEach(research -> research.request(clock.instant()));
	}

	/** Items whose price is still being looked for, also those waiting for the usage limit to end. */
	@Transactional(readOnly = true)
	public Set<UUID> findUnfinished() {
		return Stream.concat(researches.findByStatus(PriceResearchStatus.PENDING).stream(),
				researches.findByFailureReason(FailureReason.RATE_LIMITED).stream())
				.map(PriceResearch::getItemId)
				.collect(Collectors.toUnmodifiableSet());
	}

	/** Returns what was found; empty when nobody has asked for prices of this item yet. */
	@Transactional(readOnly = true)
	public Optional<PriceDetails> find(UUID itemId) {
		return researches.findById(itemId).map(research -> {
			List<Offer> offers = research.getOffers().stream().sorted(Comparator.comparing(Offer::price)).toList();
			Optional<PriceStatistics> statistics = PriceStatistics.of(offers.stream().map(Offer::price).toList());
			return new PriceDetails(research.getStatus(), research.getFailureReason().orElse(null),
					statistics.orElse(null), statistics.map(PriceStatistics::suggestedPrice).orElse(null), offers,
					research.getUpdatedAt());
		});
	}

}
