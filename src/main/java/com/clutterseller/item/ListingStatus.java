package com.clutterseller.item;

/**
 * Lifecycle of a {@link Listing}; the allowed transitions are the methods of that class.
 */
public enum ListingStatus {

	/** The marketplace is selected, but the item is not published there yet. */
	PENDING,
	/** Published; has a link and a date. */
	ACTIVE,
	/** No longer offered; has a {@link CloseReason}. */
	CLOSED

}
