package com.clutterseller.photo;

import java.io.IOException;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import com.clutterseller.photo.InvalidPhotoException.Reason;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.InputStreamSource;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Entry point of the photo module: processes uploads and keeps photo files and their metadata consistent.
 *
 * <p>The disk does not take part in database transactions, so files are written before the commit and removed after
 * a rollback, while deletion happens only after the commit. A crash in between can leave orphaned files, but never
 * a photo row without its file.
 *
 * <p>Methods that change data belong to a larger change of the item, so they require the caller's transaction.
 */
@Service
public class PhotoService {

	private static final Logger log = LoggerFactory.getLogger(PhotoService.class);

	private final PhotoRepository photos;

	private final PhotoStorage storage;

	private final ImageProcessor imageProcessor;

	private final Clock clock;

	PhotoService(PhotoRepository photos, PhotoStorage storage, ImageProcessor imageProcessor, Clock clock) {
		this.photos = photos;
		this.storage = storage;
		this.imageProcessor = imageProcessor;
		this.clock = clock;
	}

	/**
	 * Processes uploads one after another, so that only one decoded image is in memory at a time.
	 * This is slow; call it before opening a transaction, so as not to hold a database connection meanwhile.
	 * @throws InvalidPhotoException when any of the uploads is not an acceptable photo
	 */
	public List<ProcessedPhoto> process(List<? extends InputStreamSource> uploads) {
		List<ProcessedPhoto> processed = new ArrayList<>(uploads.size());
		for (InputStreamSource upload : uploads) {
			processed.add(imageProcessor.process(read(upload)));
		}
		return processed;
	}

	private static byte[] read(InputStreamSource upload) {
		try (var in = upload.getInputStream()) {
			return in.readAllBytes();
		}
		catch (IOException e) {
			throw new InvalidPhotoException(Reason.UNREADABLE, "Uploaded photo cannot be read", e);
		}
	}

	/**
	 * Stores the photos of a new item in the given order; the first one becomes the main photo.
	 */
	@Transactional(propagation = Propagation.MANDATORY)
	public List<PhotoDetails> store(UUID itemId, List<ProcessedPhoto> processedPhotos) {
		// Registered before the first write, so that a failure halfway through is cleaned up as well.
		deleteFilesAfterRollback(itemId);
		Instant now = clock.instant();
		List<Photo> stored = new ArrayList<>(processedPhotos.size());
		for (ProcessedPhoto processed : processedPhotos) {
			UUID photoId = UUID.randomUUID();
			storage.save(itemId, photoId, processed.image(), processed.thumbnail());
			stored.add(new Photo(photoId, itemId, stored.size(), processed.image().length, processed.width(),
					processed.height(), now));
		}
		return photos.saveAll(stored).stream().map(PhotoDetails::of).toList();
	}

	/**
	 * Returns the photos of an item, main photo first.
	 */
	@Transactional(readOnly = true)
	public List<PhotoDetails> findByItem(UUID itemId) {
		return photos.findByItemIdOrderByPosition(itemId).stream().map(PhotoDetails::of).toList();
	}

	/**
	 * Returns the photos of many items with a single query, main photo first. Items without photos are absent.
	 */
	@Transactional(readOnly = true)
	public Map<UUID, List<PhotoDetails>> findByItems(Collection<UUID> itemIds) {
		return photos.findByItemIdInOrderByPosition(itemIds).stream()
				.collect(Collectors.groupingBy(Photo::getItemId,
						Collectors.mapping(PhotoDetails::of, Collectors.toList())));
	}

	/**
	 * Changes the order of an item's photos; the first one becomes the main photo.
	 * @throws InvalidPhotoOrderException when {@code photoIds} is not a permutation of the item's photos
	 */
	@Transactional(propagation = Propagation.MANDATORY)
	public void reorder(UUID itemId, List<UUID> photoIds) {
		Map<UUID, Photo> byId = photos.findByItemIdOrderByPosition(itemId).stream()
				.collect(Collectors.toMap(Photo::getId, photo -> photo));
		Set<UUID> distinctIds = new HashSet<>(photoIds);
		if (distinctIds.size() != photoIds.size() || !distinctIds.equals(byId.keySet())) {
			throw new InvalidPhotoOrderException(itemId);
		}
		for (int position = 0; position < photoIds.size(); position++) {
			byId.get(photoIds.get(position)).moveTo(position);
		}
	}

	/**
	 * Deletes the photo files of an item once the current transaction, which deletes the item, commits.
	 * The photo rows are removed by the database together with the item (ON DELETE CASCADE).
	 */
	@Transactional(propagation = Propagation.MANDATORY)
	public void deleteFilesAfterCommit(UUID itemId) {
		TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {

			@Override
			public void afterCommit() {
				deleteFilesQuietly(itemId);
			}

		});
	}

	/**
	 * Returns one stored file of a photo.
	 * @throws PhotoNotFoundException when there is no such file
	 */
	public Resource load(UUID itemId, UUID photoId, PhotoVariant variant) {
		return storage.load(itemId, photoId, variant);
	}

	private void deleteFilesAfterRollback(UUID itemId) {
		TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {

			@Override
			public void afterCompletion(int status) {
				// Not for STATUS_UNKNOWN: the commit may have succeeded, and orphaned files are the lesser evil.
				if (status == STATUS_ROLLED_BACK) {
					deleteFilesQuietly(itemId);
				}
			}

		});
	}

	/** The transaction is already over, so a failure here must not turn the outcome into an error. */
	private void deleteFilesQuietly(UUID itemId) {
		try {
			storage.deleteAll(itemId);
		}
		catch (PhotoStorageException e) {
			log.warn("Orphaned photo files left on disk for item {}", itemId, e);
		}
	}

}
