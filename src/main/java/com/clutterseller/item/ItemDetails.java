package com.clutterseller.item;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import com.clutterseller.photo.PhotoDetails;

/**
 * Everything about one item; photos in display order, main photo first. {@code draft} is null until AI generates it,
 * {@code price} until the owner sets it. {@code wantedMarketplaces} are those whose forms will be filled in
 * right after the approval; empty after it. {@code approvedAutomatically} tells that the approval will not wait for the
 * owner.
 */
public record ItemDetails(UUID id, long version, ItemStatus status, FailureReason failureReason, String note, Draft draft,
		BigDecimal price, Set<Marketplace> wantedMarketplaces, boolean approvedAutomatically, Instant createdAt, Instant updatedAt, List<PhotoDetails> photos, List<ListingDetails> listings) {

	/**
	 * Presence on one selected marketplace. {@code url} and {@code listedAt} are null until published there,
	 * {@code closedAt} and {@code closeReason} until closed; {@code soldPrice} is in PLN and optional.
	 */
	public record ListingDetails(Marketplace marketplace, ListingStatus status, String url, Instant listedAt,
			Instant closedAt, CloseReason closeReason, BigDecimal soldPrice) {
	}

	static ItemDetails of(Item item, List<PhotoDetails> photos) {
		List<ListingDetails> listings = item.getListings().stream()
				.sorted(Comparator.comparing(Listing::getMarketplace))
				.map(listing -> new ListingDetails(listing.getMarketplace(), listing.getStatus(),
						listing.getUrl(), listing.getListedAt(), listing.getClosedAt(), listing.getCloseReason(),
						listing.getSoldPrice()))
				.toList();
		return new ItemDetails(item.getId(), item.getVersion(), item.getStatus(), item.getFailureReason().orElse(null),
				item.getNote().orElse(null), item.getDraft().orElse(null), item.getPrice().orElse(null), item.getWantedMarketplaces(),
				item.isApprovedAutomatically(),
				item.getCreatedAt(), item.getUpdatedAt(), photos, listings);
	}

}
