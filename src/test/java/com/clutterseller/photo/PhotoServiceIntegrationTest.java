package com.clutterseller.photo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.clutterseller.TestcontainersConfiguration;
import com.clutterseller.item.Item;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.core.io.ByteArrayResource;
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
	void changesRequireTransactionOfCaller() {
		assertThatThrownBy(() -> photoService.store(UUID.randomUUID(), List.of()))
				.isInstanceOf(IllegalTransactionStateException.class);
	}

	private UUID createItemWithPhoto() {
		Item item = new Item(null, Instant.now());
		entityManager.persist(item);
		photoService.store(item.getId(),
				photoService.process(List.of(new ByteArrayResource(TestImages.jpeg(10, 10)))));
		return item.getId();
	}

	private Path directory(UUID itemId) {
		return properties.storageDir().resolve(itemId.toString());
	}

}
