package com.clutterseller.item;

/**
 * Thrown when an operation does not fit the current state of a listing or its item.
 */
public class IllegalListingOperationException extends IllegalStateException {

	public IllegalListingOperationException(String message) {
		super(message);
	}

}
