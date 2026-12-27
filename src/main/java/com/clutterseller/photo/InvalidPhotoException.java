package com.clutterseller.photo;

/**
 * Thrown when an uploaded file cannot be accepted as a photo.
 */
public class InvalidPhotoException extends RuntimeException {

	/** Why the upload was rejected. */
	public enum Reason {

		/** The content is not JPEG or PNG. */
		UNSUPPORTED_FORMAT,
		/** The image has more pixels than allowed. */
		TOO_MANY_PIXELS,
		/** The content looks like a supported format but cannot be decoded. */
		UNREADABLE

	}

	private final Reason reason;

	private final Integer photoIndex;

	public InvalidPhotoException(Reason reason, String message) {
		this(reason, message, null);
	}

	public InvalidPhotoException(Reason reason, String message, Throwable cause) {
		super(message, cause);
		this.reason = reason;
		this.photoIndex = null;
	}

	/** Adds which photo of the request was rejected. */
	InvalidPhotoException(int photoIndex, InvalidPhotoException cause) {
		super(cause.getMessage(), cause);
		this.reason = cause.reason;
		this.photoIndex = photoIndex;
	}

	public Reason reason() {
		return reason;
	}

	/** Zero-based index of the photo within the request; null when unknown. */
	public Integer photoIndex() {
		return photoIndex;
	}

}
