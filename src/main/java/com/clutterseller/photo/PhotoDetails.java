package com.clutterseller.photo;

import java.util.UUID;

/**
 * A photo as shown to clients; the files are served by {@link PhotoController}.
 */
public record PhotoDetails(UUID id, int position, int width, int height) {

	static PhotoDetails of(Photo photo) {
		return new PhotoDetails(photo.getId(), photo.getPosition(), photo.getWidth(), photo.getHeight());
	}

}
