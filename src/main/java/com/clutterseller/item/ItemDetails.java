package com.clutterseller.item;

import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

import com.clutterseller.photo.PhotoDetails;

/**
 * Everything about one item; photos in display order, main photo first.
 */
public record ItemDetails(UUID id, ItemStatus status, FailureReason failureReason, String note, Instant createdAt,
		Instant updatedAt, List<PhotoDetails> photos, List<ListingDetails> listings) {

	/** Presence on one marketplace; {@code listedAt} and {@code url} are null until published there. */
	public record ListingDetails(Marketplace marketplace, boolean selected, Instant listedAt, String url) {
	}

	static ItemDetails of(Item item, List<PhotoDetails> photos) {
		List<ListingDetails> listings = item.getListings().stream()
				.sorted(Comparator.comparing(Listing::getMarketplace))
				.map(listing -> new ListingDetails(listing.getMarketplace(), listing.isSelected(),
						listing.getListedAt(), listing.getUrl()))
				.toList();
		return new ItemDetails(item.getId(), item.getStatus(), item.getFailureReason().orElse(null),
				item.getNote().orElse(null), item.getCreatedAt(), item.getUpdatedAt(), photos, listings);
	}

}
