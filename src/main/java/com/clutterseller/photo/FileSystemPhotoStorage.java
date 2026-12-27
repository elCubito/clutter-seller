package com.clutterseller.photo;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Stream;

import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;

/**
 * {@link PhotoStorage} on the local file system (in production: a Docker volume on the NAS).
 *
 * <p>Layout under the root directory:
 * <pre>
 * {root}/{itemId}/{photoId}.jpg        FULL
 * {root}/{itemId}/{photoId}.thumb.jpg  THUMBNAIL
 * </pre>
 * The root directory is created on first save if it does not exist. Paths are built only from UUIDs, never from
 * client-supplied file names, so they cannot escape the root.
 */
class FileSystemPhotoStorage implements PhotoStorage {

	private final Path root;

	FileSystemPhotoStorage(Path root) {
		this.root = Objects.requireNonNull(root);
	}

	@Override
	public void save(UUID itemId, UUID photoId, byte[] image, byte[] thumbnail) {
		try {
			Files.createDirectories(itemDirectory(itemId));
			writeAtomically(file(itemId, photoId, PhotoVariant.FULL), image);
			writeAtomically(file(itemId, photoId, PhotoVariant.THUMBNAIL), thumbnail);
		}
		catch (IOException e) {
			throw new PhotoStorageException("Cannot save photo " + photoId + " of item " + itemId, e);
		}
	}

	@Override
	public Resource load(UUID itemId, UUID photoId, PhotoVariant variant) {
		Path file = file(itemId, photoId, variant);
		try {
			// Unlike Files.exists, tells a missing file from one that cannot be accessed.
			Files.readAttributes(file, BasicFileAttributes.class);
		}
		catch (NoSuchFileException e) {
			throw new PhotoNotFoundException(itemId, photoId);
		}
		catch (IOException e) {
			throw new PhotoStorageException("Cannot access photo " + photoId + " of item " + itemId, e);
		}
		return new FileSystemResource(file);
	}

	@Override
	public void deleteAll(UUID itemId) {
		Path directory = itemDirectory(itemId);
		if (Files.notExists(directory)) {
			return;
		}
		try {
			// Reverse order puts files before the directory that contains them.
			List<Path> deepestFirst;
			try (Stream<Path> paths = Files.walk(directory)) {
				deepestFirst = paths.sorted(Comparator.reverseOrder()).toList();
			}
			for (Path path : deepestFirst) {
				Files.deleteIfExists(path);
			}
		}
		catch (IOException | UncheckedIOException e) {
			throw new PhotoStorageException("Cannot delete photos of item " + itemId, e);
		}
	}

	private static void writeAtomically(Path target, byte[] content) throws IOException {
		// Same directory as the target, because an atomic move only works within one file system.
		Path temp = Files.createTempFile(target.getParent(), "upload", ".tmp");
		try {
			Files.write(temp, content);
			Files.move(temp, target, StandardCopyOption.ATOMIC_MOVE);
		}
		finally {
			// No-op after a successful move.
			Files.deleteIfExists(temp);
		}
	}

	private Path itemDirectory(UUID itemId) {
		return root.resolve(itemId.toString());
	}

	private Path file(UUID itemId, UUID photoId, PhotoVariant variant) {
		String suffix = switch (variant) {
			case FULL -> ".jpg";
			case THUMBNAIL -> ".thumb.jpg";
		};
		return itemDirectory(itemId).resolve(photoId + suffix);
	}

}
