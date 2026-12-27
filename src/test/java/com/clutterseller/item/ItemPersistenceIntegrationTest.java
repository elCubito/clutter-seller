package com.clutterseller.item;

import static com.clutterseller.item.Marketplace.OLX;
import static com.clutterseller.item.Marketplace.VINTED;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

import com.clutterseller.TestcontainersConfiguration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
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
	void savesNewItem() {
		UUID id = items.save(new Item("Kurtka zimowa", NOW)).getId();

		Item item = items.findById(id).orElseThrow();
		assertThat(item.getStatus()).isEqualTo(ItemStatus.NEW);
		assertThat(item.getNote()).contains("Kurtka zimowa");
		assertThat(item.getFailureReason()).isEmpty();
		assertThat(item.getCreatedAt()).isEqualTo(NOW);
	}

	@Test
	void savesListingThroughItsWholeLifecycle() {
		UUID id = saveApproved(Set.of(OLX, VINTED));
		String url = url(OLX);
		assertListing(id, OLX, ListingStatus.PENDING, null, null, null, null);

		change(id, item -> item.recordListing(OLX, url, NOW));
		assertListing(id, OLX, ListingStatus.ACTIVE, url, null, null, null);

		change(id, item -> item.recordSale(OLX, new BigDecimal("49.99"), NOW));
		assertListing(id, OLX, ListingStatus.CLOSED, url, NOW, CloseReason.SOLD, new BigDecimal("49.99"));

		change(id, item -> item.undoSale(OLX, NOW));
		assertListing(id, OLX, ListingStatus.ACTIVE, url, null, null, null);

		for (CloseReason reason : List.of(CloseReason.EXPIRED, CloseReason.WITHDRAWN)) {
			change(id, item -> item.closeListing(OLX, reason, NOW));
			assertListing(id, OLX, ListingStatus.CLOSED, url, NOW, reason, null);
			change(id, item -> item.resumeListing(OLX, url, NOW));
		}
	}

	@Test
	void droppingUnpublishedMarketplaceDeletesItsRow() {
		UUID id = saveApproved(Set.of(OLX, VINTED));

		change(id, item -> {
			item.reopen(NOW);
			item.approve(Set.of(VINTED), NOW);
		});

		assertThat(countListings(id)).isEqualTo(1);
		assertListing(id, VINTED, ListingStatus.PENDING, null, null, null, null);
	}

	@Test
	void rejectsLinkUsedByAnotherListing() {
		String url = url(OLX);
		change(saveApproved(Set.of(OLX)), item -> item.recordListing(OLX, url, NOW));
		UUID other = saveApproved(Set.of(OLX));

		assertThatThrownBy(() -> change(other, item -> item.recordListing(OLX, url, NOW)))
				.isInstanceOf(DataIntegrityViolationException.class)
				.hasMessageContaining("listing_url_uk");
	}

	@Test
	void changingListingChangesVersionOfItem() {
		UUID id = saveApproved(Set.of(OLX, VINTED));
		long before = version(id);

		change(id, item -> item.recordListing(OLX, url(OLX), NOW.plusSeconds(1)));

		// The status is still APPROVED, yet a concurrent change of the same item has to be detected.
		assertThat(version(id)).isGreaterThan(before);
	}

	@Test
	void deletingItemDeletesItsListings() {
		UUID id = saveApproved(Set.of(OLX, VINTED));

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
				INSERT INTO item (id, version, status, failure_reason, draft, price, created_at, updated_at)
				VALUES (gen_random_uuid(), 0, ?, ?, ?, 10, now(), now())
				""").param(status.name()).param(reason)
				// Readable by other tests that share the database.
				.param(new DraftConverter().convertToDatabaseColumn(Drafts.JACKET)).update();

		assertThat(inserted).isEqualTo(1);
	}

	private UUID saveApproved(Set<Marketplace> marketplaces) {
		// Approved in a later transaction than created, as in real use: listings are added to a stored item.
		UUID id = items.save(new Item(null, NOW)).getId();
		change(id, item -> {
			item.transitionTo(ItemStatus.PROCESSING, NOW);
			item.completeGeneration(Drafts.JACKET, NOW);
			item.edit(Drafts.JACKET, BigDecimal.TEN, NOW);
			item.approve(marketplaces, NOW);
		});
		return id;
	}

	private void change(UUID id, Consumer<Item> change) {
		tx.executeWithoutResult(status -> change.accept(items.findById(id).orElseThrow()));
	}

	private void assertListing(UUID id, Marketplace marketplace, ListingStatus status, String url, Instant closedAt,
			CloseReason reason, BigDecimal price) {
		tx.executeWithoutResult(ignored -> assertThat(items.findById(id).orElseThrow().listing(marketplace)).get()
				.extracting(Listing::getStatus, Listing::getUrl, Listing::getListedAt, Listing::getClosedAt,
						Listing::getCloseReason, Listing::getSoldPrice)
				.containsExactly(status, url, url == null ? null : NOW, closedAt, reason, price));
	}

	private static String url(Marketplace marketplace) {
		return "https://www." + marketplace.domain() + "/" + UUID.randomUUID();
	}

	private long version(UUID itemId) {
		return jdbc.sql("SELECT version FROM item WHERE id = ?").param(itemId).query(Long.class).single();
	}

	private long countListings(UUID itemId) {
		return jdbc.sql("SELECT count(*) FROM listing WHERE item_id = ?").param(itemId).query(Long.class).single();
	}

}
