package com.clutterseller.item;

import static com.clutterseller.item.Marketplace.OLX;
import static com.clutterseller.item.Marketplace.VINTED;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.stream.Stream;

import com.clutterseller.item.ItemDetails.ListingDetails;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Listings of an {@link Item} and the item status that follows from them.
 */
class ItemListingsTest {

	private static final Instant T0 = Instant.parse("2026-11-01T10:00:00Z");

	private static final Instant T1 = Instant.parse("2026-11-02T10:00:00Z");

	private static final Instant T2 = Instant.parse("2026-11-03T10:00:00Z");

	private static final String OLX_URL = "https://www.olx.pl/d/oferta/1";

	private static final String OLX_URL_2 = "https://www.olx.pl/d/oferta/2";

	private static final String VINTED_URL = "https://www.vinted.pl/items/1";

	/** States a listing can be in, reached on the OLX listing of an item that is also selected for Vinted. */
	private static final Map<String, Consumer<Item>> STATES = Map.of(
			"PENDING", item -> {
			},
			"ACTIVE", item -> item.recordListing(OLX, OLX_URL, T1),
			"EXPIRED", item -> {
				item.recordListing(OLX, OLX_URL, T1);
				item.closeListing(OLX, CloseReason.EXPIRED, T1);
			},
			"WITHDRAWN", item -> {
				item.recordListing(OLX, OLX_URL, T1);
				item.closeListing(OLX, CloseReason.WITHDRAWN, T1);
			},
			"SOLD", item -> {
				item.recordListing(OLX, OLX_URL, T1);
				item.recordSale(OLX, null, T1);
			});

	private static final Map<String, Consumer<Item>> OPERATIONS = Map.of(
			"publish", item -> item.recordListing(OLX, OLX_URL_2, T2),
			"drop", item -> item.dropMarketplace(OLX, T2),
			"sell", item -> item.recordSale(OLX, BigDecimal.TEN, T2),
			"close", item -> item.closeListing(OLX, CloseReason.EXPIRED, T2),
			"resume", item -> item.resumeListing(OLX, OLX_URL_2, T2),
			"undoSale", item -> item.undoSale(OLX, T2),
			"changeUrl", item -> item.changeListingUrl(OLX, OLX_URL_2, T2));

	/** Expected table, written out independently of the implementation. */
	private static final Map<String, Set<String>> ALLOWED = Map.of(
			"PENDING", Set.of("publish", "drop"),
			"ACTIVE", Set.of("sell", "close", "changeUrl"),
			"EXPIRED", Set.of("resume"),
			"WITHDRAWN", Set.of("resume"),
			"SOLD", Set.of("undoSale"));

	static Stream<Arguments> everyOperationInEveryState() {
		return STATES.keySet().stream().flatMap(state -> OPERATIONS.keySet().stream()
				.map(operation -> Arguments.of(state, operation, ALLOWED.get(state).contains(operation))));
	}

	@ParameterizedTest(name = "{0}: {1} allowed = {2}")
	@MethodSource("everyOperationInEveryState")
	void allowsOnlyOperationsFromTable(String state, String operation, boolean allowed) {
		Item item = approved(OLX, VINTED);
		STATES.get(state).accept(item);
		String before = describe(item);

		if (allowed) {
			OPERATIONS.get(operation).accept(item);
			assertThat(describe(item)).isNotEqualTo(before);
			assertThat(item.getUpdatedAt()).isEqualTo(T2);
		}
		else {
			assertThatThrownBy(() -> OPERATIONS.get(operation).accept(item))
					.isInstanceOf(IllegalListingOperationException.class);
			assertThat(describe(item)).isEqualTo(before);
		}
	}

	@Test
	void approvalCreatesPendingListingsForGivenMarketplacesOnly() {
		Item item = approved(VINTED);

		assertThat(item.getStatus()).isEqualTo(ItemStatus.APPROVED);
		assertThat(item.listing(OLX)).isEmpty();
		assertThat(listing(item, VINTED).getStatus()).isEqualTo(ListingStatus.PENDING);
	}

	@Test
	void approvalRequiresMarketplace() {
		Item item = readyForReview();

		assertThatThrownBy(() -> item.approve(Set.of(), T0)).isInstanceOf(IllegalArgumentException.class);
		assertThat(item.getStatus()).isEqualTo(ItemStatus.READY_FOR_REVIEW);
	}

	@Test
	void approvalRequiresReadyForReview() {
		Item item = new Item(null, T0);

		assertThatThrownBy(() -> item.approve(Set.of(OLX), T0)).isInstanceOf(IllegalStatusTransitionException.class);
		assertThat(item.getListings()).isEmpty();
	}

	@Test
	void becomesListedOncePublishedOnEverySelectedMarketplace() {
		Item item = approved(OLX, VINTED);

		item.recordListing(OLX, OLX_URL, T1);
		assertThat(item.getStatus()).isEqualTo(ItemStatus.APPROVED);

		item.recordListing(VINTED, VINTED_URL, T2);
		assertThat(item.getStatus()).isEqualTo(ItemStatus.LISTED);
		assertThat(olx(item).getUrl()).isEqualTo(OLX_URL);
		assertThat(olx(item).getListedAt()).isEqualTo(T1);
	}

	@Test
	void saleLeavesOtherListingActiveUntilClosed() {
		Item item = listedOnBoth();

		item.recordSale(OLX, new BigDecimal("50.00"), T2);

		assertThat(item.getStatus()).isEqualTo(ItemStatus.SOLD);
		assertThat(olx(item).getSoldPrice()).isEqualByComparingTo("50");
		assertThat(olx(item).getClosedAt()).isEqualTo(T2);
		assertThat(listing(item, VINTED).getStatus()).isEqualTo(ListingStatus.ACTIVE);

		item.closeListing(VINTED, CloseReason.WITHDRAWN, T2);
		assertThat(item.getStatus()).isEqualTo(ItemStatus.SOLD);
	}

	@Test
	void soldItemCannotBeSoldPublishedOrResumedElsewhere() {
		Item item = listedOnBoth();
		item.recordSale(OLX, null, T2);
		assertThatThrownBy(() -> item.recordSale(VINTED, null, T2))
				.isInstanceOf(IllegalListingOperationException.class);
		item.closeListing(VINTED, CloseReason.EXPIRED, T2);
		assertThatThrownBy(() -> item.resumeListing(VINTED, VINTED_URL, T2))
				.isInstanceOf(IllegalListingOperationException.class);

		Item soldEarly = approved(OLX, VINTED);
		soldEarly.recordListing(OLX, OLX_URL, T1);
		soldEarly.recordSale(OLX, null, T1);
		assertThat(soldEarly.getStatus()).isEqualTo(ItemStatus.SOLD);
		assertThatThrownBy(() -> soldEarly.recordListing(VINTED, VINTED_URL, T2))
				.isInstanceOf(IllegalListingOperationException.class);
	}

	@Test
	void undoingSaleRestoresPreviousStatusLinkAndDate() {
		Item listed = listedOnBoth();
		listed.recordSale(OLX, BigDecimal.TEN, T2);
		listed.undoSale(OLX, T2);

		assertThat(listed.getStatus()).isEqualTo(ItemStatus.LISTED);
		assertThat(olx(listed).getUrl()).isEqualTo(OLX_URL);
		assertThat(olx(listed).getListedAt()).isEqualTo(T1);
		assertThat(olx(listed).getClosedAt()).isNull();
		assertThat(olx(listed).getCloseReason()).isNull();
		assertThat(olx(listed).getSoldPrice()).isNull();

		Item partlyListed = approved(OLX, VINTED);
		partlyListed.recordListing(OLX, OLX_URL, T1);
		partlyListed.recordSale(OLX, null, T2);
		partlyListed.undoSale(OLX, T2);
		assertThat(partlyListed.getStatus()).isEqualTo(ItemStatus.APPROVED);
	}

	@Test
	void isArchivedWhenEveryListingClosedAndListedAgainWhenResumed() {
		Item item = listedOnBoth();

		item.closeListing(OLX, CloseReason.EXPIRED, T1);
		assertThat(item.getStatus()).isEqualTo(ItemStatus.LISTED);
		item.closeListing(VINTED, CloseReason.WITHDRAWN, T1);
		assertThat(item.getStatus()).isEqualTo(ItemStatus.ARCHIVED);

		item.resumeListing(OLX, OLX_URL_2, T2);
		assertThat(item.getStatus()).isEqualTo(ItemStatus.LISTED);
		assertThat(olx(item).getUrl()).isEqualTo(OLX_URL_2);
		assertThat(olx(item).getListedAt()).isEqualTo(T2);
		assertThat(olx(item).getCloseReason()).isNull();
	}

	@Test
	void approvingAgainDropsOnlyUnpublishedListings() {
		Item item = approved(OLX, VINTED);
		item.recordListing(OLX, OLX_URL, T1);
		item.reopen(T1);

		item.approve(Set.of(), T2);

		assertThat(item.getListings()).extracting(Listing::getMarketplace).containsExactly(OLX);
		assertThat(olx(item).getUrl()).isEqualTo(OLX_URL);
		assertThat(item.getStatus()).isEqualTo(ItemStatus.LISTED);
	}

	@Test
	void approvingAgainKeepsClosedListingOfDeselectedMarketplace() {
		Item item = approved(OLX, VINTED);
		item.recordListing(OLX, OLX_URL, T1);
		item.closeListing(OLX, CloseReason.EXPIRED, T1);
		item.reopen(T1);

		item.approve(Set.of(VINTED), T2);

		assertThat(olx(item).getCloseReason()).isEqualTo(CloseReason.EXPIRED);
		assertThat(olx(item).getUrl()).isEqualTo(OLX_URL);
		assertThat(item.getStatus()).isEqualTo(ItemStatus.APPROVED);
	}

	@Test
	void approvingAgainWithoutMarketplaceRequiresPublishedListing() {
		Item item = approved(OLX);
		item.reopen(T1);

		assertThatThrownBy(() -> item.approve(Set.of(), T2)).isInstanceOf(IllegalArgumentException.class);
		assertThat(item.getStatus()).isEqualTo(ItemStatus.READY_FOR_REVIEW);
		assertThat(olx(item).getStatus()).isEqualTo(ListingStatus.PENDING);
	}

	@Test
	void detailsShowListingsInMarketplaceOrder() {
		Item item = approved(VINTED);
		item.reopen(T0);
		item.approve(Set.of(OLX, VINTED), T0); // adds OLX after Vinted
		item.recordListing(OLX, OLX_URL, T1);
		item.recordSale(OLX, BigDecimal.TEN, T2);

		assertThat(ItemDetails.of(item, List.of()).listings()).containsExactly(
				new ListingDetails(OLX, ListingStatus.CLOSED, OLX_URL, T1, T2, CloseReason.SOLD, BigDecimal.TEN),
				new ListingDetails(VINTED, ListingStatus.PENDING, null, null, null, null, null));
	}

	@Test
	void approvingAgainKeepsAndAddsSelectedMarketplaces() {
		Item item = approved(OLX);
		Listing before = olx(item);
		item.reopen(T1);

		item.approve(Set.of(OLX, VINTED), T2);

		assertThat(olx(item)).isSameAs(before);
		assertThat(item.getListings()).hasSize(2);
		assertThat(item.getStatus()).isEqualTo(ItemStatus.APPROVED);
	}

	@Test
	void approvingAgainWithNothingLeftToOfferArchives() {
		Item item = approved(OLX, VINTED);
		item.recordListing(OLX, OLX_URL, T1);
		item.closeListing(OLX, CloseReason.EXPIRED, T1);
		item.reopen(T1);

		item.approve(Set.of(OLX), T2);

		assertThat(item.getStatus()).isEqualTo(ItemStatus.ARCHIVED);
	}

	@Test
	void listingsCannotChangeWhileItemIsEdited() {
		Item item = approved(OLX, VINTED);
		item.recordListing(OLX, OLX_URL, T1);
		item.reopen(T1);

		assertThatThrownBy(() -> item.recordSale(OLX, null, T2)).isInstanceOf(IllegalListingOperationException.class);
		assertThatThrownBy(() -> item.recordListing(VINTED, VINTED_URL, T2))
				.isInstanceOf(IllegalListingOperationException.class);
	}

	@Test
	void isListedOnceTheUnpublishedMarketplaceIsDroppedAndWaitsAgainWhenAdded() {
		Item item = approved(OLX, VINTED);
		item.recordListing(OLX, OLX_URL, T1);

		item.dropMarketplace(VINTED, T2);
		assertThat(item.getStatus()).isEqualTo(ItemStatus.LISTED);
		assertThat(item.listing(VINTED)).isEmpty();

		item.addMarketplace(VINTED, T2);
		assertThat(item.getStatus()).isEqualTo(ItemStatus.APPROVED);
		assertThatThrownBy(() -> item.addMarketplace(VINTED, T2)).isInstanceOf(IllegalListingOperationException.class);

		item.recordSale(OLX, null, T2);
		item.dropMarketplace(VINTED, T2);
		assertThat(item.getStatus()).isEqualTo(ItemStatus.SOLD);
		assertThatThrownBy(() -> item.addMarketplace(VINTED, T2)).isInstanceOf(IllegalListingOperationException.class);
	}

	@Test
	void archivedItemCanBeOfferedOnAnotherMarketplace() {
		Item item = approved(OLX);
		item.recordListing(OLX, OLX_URL, T1);
		item.closeListing(OLX, CloseReason.EXPIRED, T1);

		item.addMarketplace(VINTED, T2);

		assertThat(item.getStatus()).isEqualTo(ItemStatus.APPROVED);
	}

	@Test
	void theOnlyMarketplaceCannotBeDropped() {
		Item item = approved(OLX);

		assertThatThrownBy(() -> item.dropMarketplace(OLX, T2)).isInstanceOf(OnlyMarketplaceException.class);
		assertThat(item.listing(OLX)).isPresent();
	}

	@Test
	void rejectsMarketplaceThatIsNotSelected() {
		Item item = approved(OLX);

		assertThatThrownBy(() -> item.recordListing(VINTED, VINTED_URL, T1))
				.isInstanceOf(IllegalListingOperationException.class);
	}

	@Test
	void invalidLinkChangesNothing() {
		Item item = approved(OLX);
		assertThatThrownBy(() -> item.recordListing(OLX, VINTED_URL, T1))
				.isInstanceOf(InvalidListingUrlException.class);
		assertThat(olx(item).getStatus()).isEqualTo(ListingStatus.PENDING);

		item.recordListing(OLX, OLX_URL, T1);
		item.closeListing(OLX, CloseReason.EXPIRED, T1);
		String before = describe(item);
		assertThatThrownBy(() -> item.resumeListing(OLX, "http://olx.pl/x", T2))
				.isInstanceOf(InvalidListingUrlException.class);
		assertThat(describe(item)).isEqualTo(before);
	}

	@Test
	void closingAsSoldIsNotMereClosing() {
		Item item = listedOnBoth();

		assertThatThrownBy(() -> item.closeListing(OLX, CloseReason.SOLD, T2))
				.isInstanceOf(IllegalArgumentException.class);
	}

	@ParameterizedTest
	@ValueSource(strings = { "0", "-1", "9.999" })
	void rejectsInvalidSoldPrice(BigDecimal price) {
		Item item = listedOnBoth();

		assertThatThrownBy(() -> item.recordSale(OLX, price, T2)).isInstanceOf(IllegalArgumentException.class);
		assertThat(item.getStatus()).isEqualTo(ItemStatus.LISTED);
	}

	@ParameterizedTest
	@EnumSource(Marketplace.class)
	void worksForEveryMarketplaceAlone(Marketplace marketplace) {
		Item item = approved(marketplace);

		item.recordListing(marketplace, "https://" + marketplace.domain() + "/1", T1);
		assertThat(item.getStatus()).isEqualTo(ItemStatus.LISTED);
		item.recordSale(marketplace, null, T2);
		assertThat(item.getStatus()).isEqualTo(ItemStatus.SOLD);
	}

	private static Item listedOnBoth() {
		Item item = approved(OLX, VINTED);
		item.recordListing(OLX, OLX_URL, T1);
		item.recordListing(VINTED, VINTED_URL, T1);
		return item;
	}

	private static Item approved(Marketplace... marketplaces) {
		Item item = readyForReview();
		item.approve(Set.of(marketplaces), T0);
		return item;
	}

	private static Item readyForReview() {
		Item item = new Item(null, T0);
		item.transitionTo(ItemStatus.PROCESSING, T0);
		item.completeGeneration(Drafts.JACKET, T0);
		item.edit(Drafts.JACKET, BigDecimal.TEN, T0);
		return item;
	}

	private static Listing olx(Item item) {
		return listing(item, OLX);
	}

	private static Listing listing(Item item, Marketplace marketplace) {
		return item.listing(marketplace).orElseThrow();
	}

	/** Everything that an operation on the OLX listing may change. */
	private static String describe(Item item) {
		return ItemDetails.of(item, List.of()).toString();
	}

}
