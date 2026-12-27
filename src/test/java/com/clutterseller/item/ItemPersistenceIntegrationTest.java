package com.clutterseller.item;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import com.clutterseller.TestcontainersConfiguration;
import org.junit.jupiter.api.Test;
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

	private long countListings(UUID itemId) {
		return jdbc.sql("SELECT count(*) FROM listing WHERE item_id = ?").param(itemId).query(Long.class).single();
	}

}
