package com.clutterseller.item;

import java.math.BigDecimal;
import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.clutterseller.photo.PhotoDetails;
import com.clutterseller.photo.PhotoService;
import com.clutterseller.photo.ProcessedPhoto;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.core.io.InputStreamSource;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Use cases around items. Entities stay inside: they are mapped to DTOs within the transaction, because lazy
 * associations cannot be loaded after it ends (open-in-view is off).
 */
@Service
public class ItemService {

	private final ItemRepository items;

	private final PhotoService photoService;

	private final MarketplaceProperties marketplaces;

	private final ApplicationEventPublisher events;

	private final TransactionTemplate transaction;

	private final Clock clock;

	ItemService(ItemRepository items, PhotoService photoService, MarketplaceProperties marketplaces,
			ApplicationEventPublisher events, TransactionTemplate transaction, Clock clock) {
		this.items = items;
		this.photoService = photoService;
		this.marketplaces = marketplaces;
		this.events = events;
		this.transaction = transaction;
		this.clock = clock;
	}

	/** Creates an item that the owner will review. */
	public ItemDetails create(String note, List<? extends InputStreamSource> uploads) {
		return create(note, Set.of(), uploads);
	}

	/**
	 * Creates an item with photos in the given order; the first one becomes the main photo.
	 * @param wanted marketplaces where to list it without waiting for a review; may be empty
	 */
	public ItemDetails create(String note, Set<Marketplace> wanted, List<? extends InputStreamSource> uploads) {
		// Deliberately not @Transactional: decoding photos takes seconds and must not hold a database connection.
		List<ProcessedPhoto> processedPhotos = photoService.process(uploads);
		return transaction.execute(status -> {
			Item item = items.save(new Item(note, wanted, clock.instant()));
			return ItemDetails.of(item, photoService.store(item.getId(), processedPhotos));
		});
	}

	/**
	 * Returns all items, newest first.
	 */
	@Transactional(readOnly = true)
	public List<ItemSummary> findAll() {
		List<Item> all = items.findAllByOrderByCreatedAtDesc();
		// One query for the photos of all items instead of one per item (N+1).
		Map<UUID, List<PhotoDetails>> photos = photoService.findByItems(all.stream().map(Item::getId).toList());
		return all.stream().map(item -> ItemSummary.of(item, photos.getOrDefault(item.getId(), List.of()))).toList();
	}

	@Transactional(readOnly = true)
	public ItemDetails get(UUID id) {
		return ItemDetails.of(find(id), photoService.findByItem(id));
	}

	/**
	 * Returns all items with the given status, oldest first.
	 */
	@Transactional(readOnly = true)
	public List<ItemDetails> findAllDetails(ItemStatus status) {
		List<Item> found = items.findByStatusOrderByCreatedAt(status);
		Map<UUID, List<PhotoDetails>> photos = photoService.findByItems(found.stream().map(Item::getId).toList());
		return found.stream().map(item -> ItemDetails.of(item, photos.getOrDefault(item.getId(), List.of()))).toList();
	}

	/**
	 * Stores the draft and the price edited by the owner.
	 * @param version the version the edited data comes from; if the item has changed since, nothing is overwritten
	 * @return the new version
	 * @throws OptimisticLockingFailureException if the item has changed since that version
	 */
	@Transactional
	public long edit(UUID id, long version, Draft draft, BigDecimal price) {
		Item item = find(id);
		if (item.getVersion() != version) {
			throw new OptimisticLockingFailureException("Item %s has changed since version %d".formatted(id, version));
		}
		item.edit(draft, price, clock.instant());
		return items.saveAndFlush(item).getVersion();
	}

	@Transactional
	public void approve(UUID id, Set<Marketplace> marketplaces) {
		events.publishEvent(new ItemApproved(id, find(id).approve(marketplaces, clock.instant())));
	}

	/**
	 * Approves an item that the owner wanted to be listed without a review, unless there is something to decide.
	 * @param suggestedPrice null when unknown
	 */
	@Transactional
	public void approveAsWanted(UUID id, BigDecimal suggestedPrice) {
		Set<Marketplace> approved = find(id).approveAsWanted(suggestedPrice, marketplaces, clock.instant());
		if (!approved.isEmpty()) {
			events.publishEvent(new ItemApproved(id, approved));
		}
	}

	/** The item will wait for the approval of the owner, even if they wanted it to be listed without one at first. */
	@Transactional
	public void leaveToOwner(UUID id) {
		find(id).leaveToOwner(clock.instant());
	}

	/**
	 * Takes an approved item back for editing.
	 */
	@Transactional
	public void reopen(UUID id) {
		find(id).reopen(clock.instant());
		events.publishEvent(new ItemWithdrawn(id));
	}

	@Transactional
	public void reorderPhotos(UUID id, List<UUID> photoIds) {
		find(id);
		photoService.reorder(id, photoIds);
	}

	@Transactional
	public void delete(UUID id) {
		items.delete(find(id));
		photoService.deleteFilesAfterCommit(id);
		events.publishEvent(new ItemWithdrawn(id));
	}

	private Item find(UUID id) {
		return items.findById(id).orElseThrow(() -> new ItemNotFoundException(id));
	}

}
