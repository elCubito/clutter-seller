package com.clutterseller.photo;

/**
 * Thrown when photo files cannot be read, written or deleted, typically wrapping an {@link java.io.IOException}.
 */
public class PhotoStorageException extends RuntimeException {

	public PhotoStorageException(String message, Throwable cause) {
		super(message, cause);
	}

}
