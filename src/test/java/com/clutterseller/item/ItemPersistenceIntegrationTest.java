package com.clutterseller.item;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import com.clutterseller.TestcontainersConfiguration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.support.TransactionTemplate;

@SpringBootTest
@Import(TestcontainersConfiguration.class)
class ItemPersistenceIntegrationTest {

	// Postgres stores microseconds; truncate so the round-tripped value compares equal.
	private static final Instant NOW = Instant.now().truncatedTo(ChronoUnit.MICROS);

	@Autowired
	private ItemRepository items;

	@Autowired
	private TransactionTemplate tx;

	@Autowired
	private JdbcClient jdbc;

	@Test
	void savesNewItemWithItsListings() {
		UUID id = items.save(new Item("Kurtka zimowa", NOW)).getId();

		tx.executeWithoutResult(status -> {
			Item item = items.findById(id).orElseThrow();
			assertThat(item.getStatus()).isEqualTo(ItemStatus.NEW);
			assertThat(item.getNote()).contains("Kurtka zimowa");
			assertThat(item.getFailureReason()).isEmpty();
			assertThat(item.getCreatedAt()).isEqualTo(NOW);
			assertThat(item.getListings())
					.extracting(Listing::getMarketplace, Listing::isSelected, Listing::isListed)
					.containsExactlyInAnyOrder(
							tuple(Marketplace.OLX, false, false),
							tuple(Marketplace.VINTED, false, false));
		});
	}

	@Test
	void deletingItemDeletesItsListings() {
		UUID id = items.save(new Item(null, NOW)).getId();

		items.deleteById(id);

		assertThat(countListings(id)).isZero();
	}

	@ParameterizedTest
	@EnumSource(FailureReason.class)
	void savesEveryFailureReasonAndClearsItOnRetry(FailureReason reason) {
		Item item = new Item(null, NOW);
		item.transitionTo(ItemStatus.PROCESSING, NOW);
		item.failGeneration(reason, NOW);
		UUID id = items.save(item).getId();
		assertThat(items.findById(id).orElseThrow().getFailureReason()).contains(reason);

		tx.executeWithoutResult(status -> items.findById(id).orElseThrow().transitionTo(ItemStatus.PROCESSING, NOW));

		assertThat(items.findById(id).orElseThrow().getFailureReason()).isEmpty();
	}

	// Hibernate's schema validation does not look at CHECK constraints.
	@ParameterizedTest
	@EnumSource(ItemStatus.class)
	void databaseAcceptsEveryStatus(ItemStatus status) {
		String reason = status == ItemStatus.GENERATION_FAILED ? FailureReason.TIMEOUT.name() : null;

		int inserted = jdbc.sql("""
				INSERT INTO item (id, version, status, failure_reason, created_at, updated_at)
				VALUES (gen_random_uuid(), 0, ?, ?, now(), now())
				""").param(status.name()).param(reason).update();

		assertThat(inserted).isEqualTo(1);
	}

	private long countListings(UUID itemId) {
		return jdbc.sql("SELECT count(*) FROM listing WHERE item_id = ?").param(itemId).query(Long.class).single();
	}

}
