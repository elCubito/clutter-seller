package com.clutterseller.item;

/**
 * Tab of "My listings". Every published listing is in exactly one.
 */
public enum ListingView {

	/** Offered, and the item is still to be sold. */
	ACTIVE,

	/** Still offered although the item has been sold on another marketplace. */
	TO_CLOSE,

	CLOSED

}
