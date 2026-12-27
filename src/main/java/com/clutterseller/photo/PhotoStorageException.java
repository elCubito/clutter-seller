package com.clutterseller.photo;

/**
 * Thrown when photo files cannot be written or deleted, typically wrapping an {@link java.io.IOException}.
 */
public class PhotoStorageException extends RuntimeException {

	public PhotoStorageException(String message, Throwable cause) {
		super(message, cause);
	}

}
