package com.clutterseller.item;

/**
 * Thrown when an item is asked to move between statuses that {@link ItemStatusTransitions} does not allow.
 */
public class IllegalStatusTransitionException extends IllegalStateException {

	private final ItemStatus from;

	private final ItemStatus to;

	public IllegalStatusTransitionException(ItemStatus from, ItemStatus to) {
		super("Illegal item status transition: " + from + " -> " + to);
		this.from = from;
		this.to = to;
	}

	public ItemStatus from() {
		return from;
	}

	public ItemStatus to() {
		return to;
	}

}
