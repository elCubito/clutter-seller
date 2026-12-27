package com.clutterseller.item;

import java.time.Clock;
import java.time.Instant;
import java.util.UUID;
import java.util.function.BiConsumer;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Use cases around the listings of an item. The rules are in {@link Item}.
 */
@Service
public class ListingService {

	private final ItemRepository items;

	private final Clock clock;

	ListingService(ItemRepository items, Clock clock) {
		this.items = items;
		this.clock = clock;
	}

	/** Records that the owner published the item on a marketplace. */
	@Transactional
	public void publish(UUID itemId, Marketplace marketplace, String url) {
		change(itemId, (item, now) -> item.recordListing(marketplace, url, now));
	}

	private void change(UUID itemId, BiConsumer<Item, Instant> change) {
		change.accept(items.findById(itemId).orElseThrow(() -> new ItemNotFoundException(itemId)), clock.instant());
	}

}
