package com.clutterseller.photo;

/**
 * Stored versions of a photo. Both are sanitized JPEGs; there is no stored original with EXIF.
 */
public enum PhotoVariant {

	/** Full-size photo, long side limited by configuration. */
	FULL,
	/** Small preview for lists. */
	THUMBNAIL

}
