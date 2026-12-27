package com.clutterseller.photo;

import java.util.UUID;

import org.springframework.core.io.Resource;

/**
 * Stores photo files. Callers pass bytes that are already processed (sanitized JPEG and its thumbnail);
 * the storage does not inspect or change them.
 */
interface PhotoStorage {

	/**
	 * Stores both variants of a photo. Each file appears atomically: a reader never sees a partially written file.
	 * @throws PhotoStorageException when the files cannot be written
	 */
	void save(UUID itemId, UUID photoId, byte[] image, byte[] thumbnail);

	/**
	 * Returns a readable resource for one variant of a stored photo.
	 * @throws PhotoNotFoundException when the photo (or the whole item) has no stored file
	 * @throws PhotoStorageException when the file cannot be accessed
	 */
	Resource load(UUID itemId, UUID photoId, PhotoVariant variant);

	/**
	 * Deletes all files of an item. Does nothing when the item has no files.
	 * @throws PhotoStorageException when existing files cannot be deleted
	 */
	void deleteAll(UUID itemId);

}
