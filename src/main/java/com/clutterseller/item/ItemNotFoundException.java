package com.clutterseller.item;

import java.util.UUID;

/**
 * Thrown when a requested item does not exist.
 */
public class ItemNotFoundException extends RuntimeException {

	public ItemNotFoundException(UUID itemId) {
		super("Item " + itemId + " not found");
	}

}
