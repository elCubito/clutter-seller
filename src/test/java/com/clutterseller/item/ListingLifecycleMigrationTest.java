package com.clutterseller.item;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.UUID;

import javax.sql.DataSource;

import com.clutterseller.TestcontainersConfiguration;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * Migrates existing V2 data to V3, in a schema of its own next to the one the application uses.
 */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class ListingLifecycleMigrationTest {

	private static final String SCHEMA = "migration_test";

	@Autowired
	private DataSource dataSource;

	@Autowired
	private JdbcClient jdbc;

	private final UUID itemId = UUID.randomUUID();

	@BeforeEach
	void migrateToV2() {
		flyway("2").migrate();
		jdbc.sql("""
				INSERT INTO migration_test.item (id, version, status, created_at, updated_at)
				VALUES (?, 0, 'APPROVED', now(), now())
				""").param(itemId).update();
	}

	@AfterEach
	void dropSchema() {
		flyway("3").clean();
	}

	@Test
	void keepsSelectedAndPublishedListingsOnly() {
		UUID unselectedItem = UUID.randomUUID();
		jdbc.sql("""
				INSERT INTO migration_test.item (id, version, status, created_at, updated_at)
				VALUES (?, 0, 'NEW', now(), now())
				""").param(unselectedItem).update();
		insertV2(itemId, "OLX", true, "https://www.olx.pl/d/oferta/1");
		insertV2(itemId, "VINTED", true, null);
		insertV2(unselectedItem, "OLX", false, null);
		// Published, then deselected when the item was approved again: must not get lost.
		insertV2(unselectedItem, "VINTED", false, "https://www.vinted.pl/items/1");

		flyway("3").migrate();

		assertThat(jdbc.sql("SELECT marketplace || ' ' || status FROM migration_test.listing WHERE item_id = ?")
				.param(itemId).query(String.class).list()).containsExactlyInAnyOrder("OLX ACTIVE", "VINTED PENDING");
		assertThat(jdbc.sql("SELECT marketplace || ' ' || status FROM migration_test.listing WHERE item_id = ?")
				.param(unselectedItem).query(String.class).list()).containsExactly("VINTED ACTIVE");
	}

	// Columns: status, url, listed_at, closed_at, close_reason, sold_price
	@ParameterizedTest
	@ValueSource(strings = {
			"'PENDING', 'https://olx.pl/1', now(), null, null, null",
			"'ACTIVE', null, now(), null, null, null",
			"'ACTIVE', 'https://olx.pl/1', null, null, null, null",
			"'ACTIVE', 'https://olx.pl/1', now(), null, 'EXPIRED', null",
			"'ACTIVE', 'https://olx.pl/1', now(), null, null, 10",
			"'CLOSED', 'https://olx.pl/1', now(), null, 'EXPIRED', null",
			"'CLOSED', 'https://olx.pl/1', now(), now(), null, null",
			"'CLOSED', 'https://olx.pl/1', now(), now(), 'EXPIRED', 10",
			"'CLOSED', 'https://olx.pl/1', now(), now(), 'SOLD', 0",
			"'OTHER', 'https://olx.pl/1', now(), null, null, null" })
	void databaseRejectsInconsistentListing(String values) {
		flyway("3").migrate();

		assertThatThrownBy(() -> insertV3("OLX", values)).isInstanceOf(DataIntegrityViolationException.class);
	}

	@Test
	void databaseRejectsSecondSaleOfItem() {
		flyway("3").migrate();
		insertV3("OLX", "'CLOSED', 'https://olx.pl/1', now(), now(), 'SOLD', 10");

		assertThatThrownBy(() -> insertV3("VINTED", "'CLOSED', 'https://vinted.pl/1', now(), now(), 'SOLD', null"))
				.isInstanceOf(DataIntegrityViolationException.class)
				.hasMessageContaining("listing_one_sale_per_item_uk");
	}

	private void insertV2(UUID item, String marketplace, boolean selected, String url) {
		jdbc.sql("""
				INSERT INTO migration_test.listing (id, item_id, marketplace, selected, listed_at, url)
				VALUES (gen_random_uuid(), ?, ?, ?, CASE WHEN ?::text IS NULL THEN NULL ELSE now() END, ?)
				""").param(item).param(marketplace).param(selected).param(url).param(url).update();
	}

	private void insertV3(String marketplace, String values) {
		jdbc.sql("""
				INSERT INTO migration_test.listing
				    (id, item_id, marketplace, status, url, listed_at, closed_at, close_reason, sold_price)
				VALUES (gen_random_uuid(), ?, ?, %s)
				""".formatted(values)).param(itemId).param(marketplace).update();
	}

	private Flyway flyway(String target) {
		return Flyway.configure()
				.dataSource(dataSource)
				.schemas(SCHEMA)
				.target(target)
				.cleanDisabled(false)
				.load();
	}

}
