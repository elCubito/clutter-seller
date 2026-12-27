package com.clutterseller.photo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNoException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doCallRealMethod;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;

import java.nio.file.Path;
import java.time.Instant;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import com.clutterseller.TestcontainersConfiguration;
import com.clutterseller.item.Item;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Files on disk have to follow the outcome of the database transaction.
 */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class PhotoServiceIntegrationTest {

	@Autowired
	private PhotoService photoService;

	@Autowired
	private PhotoProperties properties;

	@MockitoSpyBean
	private PhotoStorage storage;

	@Autowired
	private EntityManager entityManager;

	@Autowired
	private TransactionTemplate tx;

	@Test
	void rollbackRemovesStoredFiles() {
		UUID itemId = tx.execute(status -> {
			UUID id = createItemWithPhoto();
			assertThat(directory(id)).isDirectory();
			status.setRollbackOnly();
			return id;
		});

		assertThat(directory(itemId)).doesNotExist();
	}

	@Test
	void rolledBackDeletionKeepsFiles() {
		UUID itemId = tx.execute(status -> createItemWithPhoto());

		tx.executeWithoutResult(status -> {
			photoService.deleteFilesAfterCommit(itemId);
			status.setRollbackOnly();
		});

		assertThat(directory(itemId)).isDirectory();
	}

	@Test
	void committedDeletionRemovesFilesOnlyAfterCommit() {
		UUID itemId = tx.execute(status -> createItemWithPhoto());

		tx.executeWithoutResult(status -> {
			photoService.deleteFilesAfterCommit(itemId);
			assertThat(directory(itemId)).isDirectory();
		});

		assertThat(directory(itemId)).doesNotExist();
	}

	@Test
	void failureHalfwayThroughStoringRemovesFilesWrittenSoFar() {
		doCallRealMethod().doThrow(new PhotoStorageException("disk full", null))
				.when(storage).save(any(), any(), any(), any());
		Item item = new Item(null, Instant.now());
		List<ProcessedPhoto> processed = process(2);

		assertThatThrownBy(() -> tx.executeWithoutResult(status -> {
			entityManager.persist(item);
			photoService.store(item.getId(), processed);
		})).isInstanceOf(PhotoStorageException.class);

		verify(storage).deleteAll(item.getId());
		assertThat(directory(item.getId())).doesNotExist();
	}

	@Test
	void failedCommitKeepsFilesBecauseItsOutcomeIsUnknown() {
		AtomicReference<UUID> itemId = new AtomicReference<>();

		assertThatThrownBy(() -> tx.executeWithoutResult(status -> {
			itemId.set(createItemWithPhoto());
			// Fails only when the deferred constraint is checked, i.e. inside COMMIT.
			entityManager.persist(new Photo(UUID.randomUUID(), itemId.get(), 0, 1, 1, 1, Instant.now()));
		})).rootCause().hasMessageContaining("photo_item_position_uk");

		assertThat(directory(itemId.get())).isDirectory();
	}

	@Test
	void failedFileDeletionDoesNotFailCommittedTransaction() {
		UUID itemId = tx.execute(status -> createItemWithPhoto());
		doThrow(new PhotoStorageException("locked", null)).when(storage).deleteAll(itemId);

		assertThatNoException().isThrownBy(() -> tx.executeWithoutResult(status -> {
			entityManager.remove(entityManager.find(Item.class, itemId));
			photoService.deleteFilesAfterCommit(itemId);
		}));

		assertThat(photoService.findByItem(itemId)).isEmpty();
	}

	@Test
	void refusesToStoreTwiceAndKeepsExistingFiles() {
		UUID itemId = tx.execute(status -> createItemWithPhoto());

		assertThatThrownBy(() -> tx.executeWithoutResult(status -> photoService.store(itemId, process(1))))
				.isInstanceOf(IllegalStateException.class);

		assertThat(directory(itemId)).isDirectory();
	}

	@Test
	void reportsWhichPhotoWasRejected() {
		var uploads = List.of(new ByteArrayResource(TestImages.jpeg(10, 10)), new ByteArrayResource(new byte[] { 1 }));

		assertThatThrownBy(() -> photoService.process(uploads))
				.isInstanceOfSatisfying(InvalidPhotoException.class, e -> assertThat(e.photoIndex()).isEqualTo(1));
	}

	@Test
	void changesRequireTransactionOfCaller() {
		assertThatThrownBy(() -> photoService.store(UUID.randomUUID(), List.of()))
				.isInstanceOf(IllegalTransactionStateException.class);
	}

	private UUID createItemWithPhoto() {
		Item item = new Item(null, Instant.now());
		entityManager.persist(item);
		photoService.store(item.getId(), process(1));
		return item.getId();
	}

	private List<ProcessedPhoto> process(int count) {
		return photoService.process(Collections.nCopies(count, new ByteArrayResource(TestImages.jpeg(10, 10))));
	}

	private Path directory(UUID itemId) {
		return properties.storageDir().resolve(itemId.toString());
	}

}
