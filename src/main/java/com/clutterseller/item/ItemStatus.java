package com.clutterseller.item;

/**
 * Lifecycle of an item. Allowed transitions are defined in {@link ItemStatusTransitions}.
 */
public enum ItemStatus {

	NEW,
	PROCESSING,
	READY_FOR_REVIEW,
	GENERATION_FAILED,
	APPROVED,
	/** Computed: published on every selected {@link Marketplace} and still offered on at least one. */
	LISTED,
	/** Computed: sold on one of the marketplaces. */
	SOLD,
	/** Computed: every listing is closed, none of them because of a sale. */
	ARCHIVED

}
