package com.clutterseller.item;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * One tab of "My listings".
 *
 * @param counts number of listings in every tab, with the same filters applied
 */
public record ListingOverview(Map<ListingView, Long> counts, List<Entry> listings) {

	/** How close a listing is to the end of its validity. */
	public enum Expiry {

		SOON, EXPIRED

	}

	/**
	 * A listing that has been published at some point.
	 *
	 * @param title title of the item
	 * @param price asking price in PLN
	 * @param mainPhotoId photo at position 0
	 * @param days how many full days it has been offered, until now or until closed
	 * @param expiry null when it is not close to the end or the validity is not configured
	 * @param soldPrice in PLN, null when not given
	 * @param itemStatus tells which actions are possible: none during a review, no resuming when sold
	 */
	public record Entry(UUID itemId, ItemStatus itemStatus, String title, BigDecimal price, UUID mainPhotoId,
			Marketplace marketplace, ListingView view, String url, Instant listedAt, long days, Expiry expiry,
			Instant closedAt, CloseReason closeReason, BigDecimal soldPrice) {
	}

}
