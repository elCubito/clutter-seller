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
	/** Computed: every selected {@link Marketplace} has a listing. Never set directly. */
	LISTED

}
