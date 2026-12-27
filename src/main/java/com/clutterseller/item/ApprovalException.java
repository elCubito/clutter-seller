package com.clutterseller.item;

/**
 * Thrown when an item lacks something it needs to be listed.
 */
public class ApprovalException extends IllegalArgumentException {

	public ApprovalException(String message) {
		super(message);
	}

}
