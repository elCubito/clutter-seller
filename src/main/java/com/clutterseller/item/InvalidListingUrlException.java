package com.clutterseller.item;

/**
 * Thrown when a link cannot be a listing on the given marketplace.
 */
public class InvalidListingUrlException extends IllegalArgumentException {

	public InvalidListingUrlException(Marketplace marketplace) {
		super("Not an https link to a page on " + marketplace.domain());
	}

}
