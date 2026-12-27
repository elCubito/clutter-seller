package com.clutterseller.photo;

import java.util.UUID;

/**
 * Thrown when a new photo order does not contain every photo of the item exactly once.
 */
public class InvalidPhotoOrderException extends RuntimeException {

	public InvalidPhotoOrderException(UUID itemId) {
		super("The new order must contain every photo of item " + itemId + " exactly once");
	}

}
