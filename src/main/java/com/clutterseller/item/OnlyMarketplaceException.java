package com.clutterseller.item;

/**
 * Thrown when an item would be left without any marketplace.
 */
public class OnlyMarketplaceException extends RuntimeException {

	public OnlyMarketplaceException(Marketplace marketplace) {
		super(marketplace + " is the only marketplace of the item");
	}

}
