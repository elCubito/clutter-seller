package com.clutterseller.photo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNoException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.core.io.Resource;

class FileSystemPhotoStorageTest {

	// The storage never looks inside the bytes, so any content will do.
	private static final byte[] IMAGE = "full image".getBytes(StandardCharsets.UTF_8);

	private static final byte[] THUMBNAIL = "thumbnail".getBytes(StandardCharsets.UTF_8);

	@TempDir
	private Path tempDir;

	private Path root;

	private FileSystemPhotoStorage storage;

	private final UUID itemId = UUID.randomUUID();

	private final UUID photoId = UUID.randomUUID();

	@BeforeEach
	void setUp() {
		root = tempDir.resolve("photos");
		storage = new FileSystemPhotoStorage(root);
	}

	@Test
	void loadsBothVariantsOfSavedPhoto() throws IOException {
		storage.save(itemId, photoId, IMAGE, THUMBNAIL);

		assertThat(read(storage.load(itemId, photoId, PhotoVariant.FULL))).isEqualTo(IMAGE);
		assertThat(read(storage.load(itemId, photoId, PhotoVariant.THUMBNAIL))).isEqualTo(THUMBNAIL);
	}

	@Test
	void storesFilesInDocumentedLayoutAndCreatesMissingRoot() {
		assertThat(root).doesNotExist();

		storage.save(itemId, photoId, IMAGE, THUMBNAIL);

		Path itemDir = root.resolve(itemId.toString());
		assertThat(itemDir.resolve(photoId + ".jpg")).hasBinaryContent(IMAGE);
		assertThat(itemDir.resolve(photoId + ".thumb.jpg")).hasBinaryContent(THUMBNAIL);
	}

	@Test
	void leavesNoTemporaryFilesBehind() throws IOException {
		storage.save(itemId, photoId, IMAGE, THUMBNAIL);
		storage.save(itemId, UUID.randomUUID(), IMAGE, THUMBNAIL);

		try (var files = Files.list(root.resolve(itemId.toString()))) {
			assertThat(files).hasSize(4).allMatch(file -> file.getFileName().toString().endsWith(".jpg"));
		}
	}

	@Test
	void throwsNotFoundForUnknownPhotoOfKnownItem() {
		storage.save(itemId, photoId, IMAGE, THUMBNAIL);
		UUID unknownPhoto = UUID.randomUUID();

		assertThatThrownBy(() -> storage.load(itemId, unknownPhoto, PhotoVariant.FULL))
				.isInstanceOf(PhotoNotFoundException.class);
	}

	@Test
	void throwsNotFoundForUnknownItem() {
		assertThatThrownBy(() -> storage.load(itemId, photoId, PhotoVariant.THUMBNAIL))
				.isInstanceOf(PhotoNotFoundException.class);
	}

	@Test
	void deleteAllRemovesOnlyThatItemsFiles() {
		UUID otherItem = UUID.randomUUID();
		UUID otherPhoto = UUID.randomUUID();
		storage.save(itemId, photoId, IMAGE, THUMBNAIL);
		storage.save(otherItem, otherPhoto, IMAGE, THUMBNAIL);

		storage.deleteAll(itemId);

		assertThat(root.resolve(itemId.toString())).doesNotExist();
		assertThatThrownBy(() -> storage.load(itemId, photoId, PhotoVariant.FULL))
				.isInstanceOf(PhotoNotFoundException.class);
		assertThat(storage.load(otherItem, otherPhoto, PhotoVariant.FULL).exists()).isTrue();
	}

	@Test
	void deleteAllOfItemWithoutFilesDoesNothing() {
		assertThatNoException().isThrownBy(() -> storage.deleteAll(itemId));
	}

	@Test
	void wrapsIoFailureWhenWriting() throws IOException {
		// The root path is taken by a regular file, so no directory can be created under it.
		Files.writeString(root, "not a directory");

		assertThatThrownBy(() -> storage.save(itemId, photoId, IMAGE, THUMBNAIL))
				.isInstanceOf(PhotoStorageException.class)
				.hasCauseInstanceOf(IOException.class);
	}

	private static byte[] read(Resource resource) throws IOException {
		try (InputStream in = resource.getInputStream()) {
			return in.readAllBytes();
		}
	}

}
