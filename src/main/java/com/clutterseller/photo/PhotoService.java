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
 * a rollback, while deletion happens only after the commit. A crash or a lost connection in between can leave
 * orphaned files, but never a photo row without its file.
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
	 * Processes uploads one after another.
	 * This is slow, as the application decodes only one image at a time; call it before opening a transaction, so as not to hold a database connection meanwhile.
	 * @throws InvalidPhotoException when any of the uploads is not an acceptable photo
	 */
	public List<ProcessedPhoto> process(List<? extends InputStreamSource> uploads) {
		List<ProcessedPhoto> processed = new ArrayList<>(uploads.size());
		for (InputStreamSource upload : uploads) {
			byte[] content = read(upload);
			try {
				processed.add(imageProcessor.process(content));
			}
			catch (InvalidPhotoException e) {
				throw new InvalidPhotoException(processed.size(), e);
			}
		}
		return processed;
	}

	private static byte[] read(InputStreamSource upload) {
		try (var in = upload.getInputStream()) {
			return in.readAllBytes();
		}
		catch (IOException e) {
			// Either a stored photo or an upload received in full, so the problem is on the server, not with the photo.
			throw new PhotoStorageException("Cannot read a photo", e);
		}
	}

	/**
	 * Stores the photos of a new item in the given order; the first one becomes the main photo.
	 * @throws IllegalStateException when the item already has photos
	 */
	@Transactional(propagation = Propagation.MANDATORY)
	public List<PhotoDetails> store(UUID itemId, List<ProcessedPhoto> processedPhotos) {
		// The cleanup below removes all files of the item, so it must never be registered for existing photos.
		if (photos.existsByItemId(itemId)) {
			throw new IllegalStateException("Item " + itemId + " already has photos");
		}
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
		// Flushed now, so that constraint violations surface before the commit, while the files can still be removed.
		return photos.saveAllAndFlush(stored).stream().map(PhotoDetails::of).toList();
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

			private boolean commitAttempted;

			@Override
			public void beforeCommit(boolean readOnly) {
				commitAttempted = true;
			}

			@Override
			public void afterCompletion(int status) {
				if (status == STATUS_COMMITTED) {
					deleteFilesQuietly(itemId);
				}
				else if (commitAttempted) {
					log.warn("Commit failed while deleting item {}; if the item is gone, its files are orphaned", itemId);
				}
			}

		});
	}

	/**
	 * Returns one stored file of a photo.
	 * @throws PhotoNotFoundException when there is no such file
	 */
	public Resource load(UUID itemId, UUID photoId, PhotoVariant variant) {
		try {
			return storage.load(itemId, photoId, variant);
		}
		catch (PhotoNotFoundException e) {
			if (photos.existsByIdAndItemId(photoId, itemId)) {
				log.error("File {} of photo {} of item {} is missing; is the photo volume mounted?", variant, photoId, itemId);
			}
			throw e;
		}
	}

	/**
	 * Returns a photo as a JPEG whose longer side is at most {@code maxDimension}.
	 * @throws PhotoNotFoundException when there is no such photo
	 */
	public byte[] loadScaled(UUID itemId, UUID photoId, int maxDimension) {
		return imageProcessor.scale(read(load(itemId, photoId, PhotoVariant.FULL)), maxDimension);
	}

	private void deleteFilesAfterRollback(UUID itemId) {
		TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {

			private boolean commitAttempted;

			@Override
			public void beforeCommit(boolean readOnly) {
				commitAttempted = true;
			}

			@Override
			public void afterCompletion(int status) {
				if (status == STATUS_COMMITTED) {
					return;
				}
				// When the connection breaks during the commit, Postgres may have committed even though Spring
				// reports a rollback. Orphaned files are the lesser evil compared to losing the photos.
				if (commitAttempted) {
					log.warn("Commit failed while creating item {}; its files were kept and may be orphaned", itemId);
					return;
				}
				deleteFilesQuietly(itemId);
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
