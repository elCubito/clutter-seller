package com.clutterseller.photo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.UUID;

import com.clutterseller.TestcontainersConfiguration;
import com.clutterseller.item.Item;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.transaction.support.TransactionTemplate;

// No @Transactional on the test: the deferred unique constraint is only checked on commit,
// so each scenario commits its own transaction through TransactionTemplate.
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class PhotoPersistenceIntegrationTest {

	private static final Instant NOW = Instant.parse("2026-11-01T12:00:00Z");

	@Autowired
	private PhotoRepository photos;

	@Autowired
	private EntityManager entityManager;

	@Autowired
	private TransactionTemplate tx;

	private UUID itemId;

	@BeforeEach
	void createItem() {
		itemId = tx.execute(status -> {
			Item item = new Item(null, NOW);
			entityManager.persist(item);
			return item.getId();
		});
	}

	@Test
	void findsPhotosOfItemInPositionOrder() {
		Photo second = photos.save(photo(1));
		Photo first = photos.save(photo(0));

		assertThat(photos.findByItemIdOrderByPosition(itemId)).containsExactly(first, second);
	}

	@Test
	void swapsPositionsWithinOneTransaction() {
		UUID a = photos.save(photo(0)).getId();
		UUID b = photos.save(photo(1)).getId();

		tx.executeWithoutResult(status -> {
			photos.findById(a).orElseThrow().moveTo(1);
			photos.findById(b).orElseThrow().moveTo(0);
		});

		assertThat(photos.findByItemIdOrderByPosition(itemId)).extracting(Photo::getId).containsExactly(b, a);
	}

	@Test
	void rejectsDuplicatePositionOnCommit() {
		photos.save(photo(0));

		assertThatThrownBy(() -> photos.save(photo(0)))
				.rootCause()
				.hasMessageContaining("photo_item_position_uk");
	}

	@Test
	void rejectsChangeBasedOnStalePhoto() {
		UUID id = photos.save(photo(0)).getId();
		Photo mine = photos.findById(id).orElseThrow();
		Photo stale = photos.findById(id).orElseThrow();
		mine.moveTo(1);
		photos.save(mine);
		stale.moveTo(2);

		assertThatThrownBy(() -> photos.save(stale)).isInstanceOf(OptimisticLockingFailureException.class);
	}

	@Test
	void deletingItemDeletesItsPhotoRows() {
		photos.save(photo(0));

		tx.executeWithoutResult(status -> entityManager.remove(entityManager.find(Item.class, itemId)));

		assertThat(photos.findByItemIdOrderByPosition(itemId)).isEmpty();
	}

	private Photo photo(int position) {
		return new Photo(UUID.randomUUID(), itemId, position, 1234, 800, 600, NOW);
	}

}
