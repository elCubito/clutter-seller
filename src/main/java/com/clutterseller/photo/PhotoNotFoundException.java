package com.clutterseller.photo;

import java.util.UUID;

/**
 * Thrown when a requested photo does not exist.
 */
public class PhotoNotFoundException extends RuntimeException {

	public PhotoNotFoundException(UUID itemId, UUID photoId) {
		super("Photo " + photoId + " of item " + itemId + " not found");
	}

}
