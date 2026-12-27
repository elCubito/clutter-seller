package com.clutterseller.item;

import static com.clutterseller.item.Marketplace.OLX;
import static com.clutterseller.item.Marketplace.VINTED;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

import java.time.Instant;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/**
 * Domain behaviour of {@link Item}. Most tests rely on {@link ItemStatusTransitions}; the transition table itself
 * is covered exhaustively in {@link ItemStatusTransitionsTest}.
 */
class ItemTest {

	private static final Instant CREATED = Instant.parse("2026-11-01T10:00:00Z");

	private static final Instant LATER = Instant.parse("2026-11-01T11:00:00Z");

	@Test
	void newItemStartsAsNewWithBothListingsUnselected() {
		Item item = new Item("Kurtka", CREATED);

		assertThat(item.getStatus()).isEqualTo(ItemStatus.NEW);
		assertThat(item.getFailureReason()).isEmpty();
		assertThat(item.getCreatedAt()).isEqualTo(CREATED);
		assertThat(item.getUpdatedAt()).isEqualTo(CREATED);
		assertThat(item.getListings())
				.extracting(Listing::getMarketplace, Listing::isSelected, Listing::isListed)
				.containsExactlyInAnyOrder(tuple(OLX, false, false), tuple(VINTED, false, false));
	}

	@Test
	void rejectsTooLongNote() {
		String note = "x".repeat(Item.NOTE_MAX_LENGTH + 1);

		assertThatThrownBy(() -> new Item(note, CREATED)).isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void movesToAllowedStatusAndUpdatesTimestamp() {
		Item item = new Item(null, CREATED);

		item.transitionTo(ItemStatus.PROCESSING, LATER);

		assertThat(item.getStatus()).isEqualTo(ItemStatus.PROCESSING);
		assertThat(item.getUpdatedAt()).isEqualTo(LATER);
	}

	@Test
	void rejectsIllegalTransitionAndKeepsState() {
		Item item = new Item(null, CREATED);

		assertThatThrownBy(() -> item.transitionTo(ItemStatus.READY_FOR_REVIEW, LATER))
				.isInstanceOf(IllegalStatusTransitionException.class);
		assertThat(item.getStatus()).isEqualTo(ItemStatus.NEW);
		assertThat(item.getUpdatedAt()).isEqualTo(CREATED);
	}

	@ParameterizedTest
	@EnumSource(names = { "GENERATION_FAILED", "APPROVED", "LISTED" })
	void statusesWithDedicatedMethodsCannotBeSetDirectly(ItemStatus target) {
		Item item = new Item(null, CREATED);

		assertThatThrownBy(() -> item.transitionTo(target, LATER)).isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void failedGenerationKeepsReasonUntilRetry() {
		Item item = new Item(null, CREATED);
		item.transitionTo(ItemStatus.PROCESSING, LATER);

		item.failGeneration(FailureReason.TIMEOUT, LATER);

		assertThat(item.getStatus()).isEqualTo(ItemStatus.GENERATION_FAILED);
		assertThat(item.getFailureReason()).contains(FailureReason.TIMEOUT);

		item.transitionTo(ItemStatus.PROCESSING, LATER);

		assertThat(item.getFailureReason()).isEmpty();
	}

	@Test
	void cannotFailGenerationThatIsNotRunning() {
		Item item = new Item(null, CREATED);

		assertThatThrownBy(() -> item.failGeneration(FailureReason.TIMEOUT, LATER))
				.isInstanceOf(IllegalStatusTransitionException.class);
		assertThat(item.getFailureReason()).isEmpty();
	}

	@Test
	void approvalSelectsExactlyGivenMarketplaces() {
		Item item = readyForReview();

		item.approve(Set.of(VINTED), LATER);

		assertThat(item.getStatus()).isEqualTo(ItemStatus.APPROVED);
		assertThat(item.listing(OLX).orElseThrow().isSelected()).isFalse();
		assertThat(item.listing(VINTED).orElseThrow().isSelected()).isTrue();
	}

	@Test
	void approvalRequiresAtLeastOneMarketplace() {
		Item item = readyForReview();

		assertThatThrownBy(() -> item.approve(Set.of(), LATER)).isInstanceOf(IllegalArgumentException.class);
		assertThat(item.getStatus()).isEqualTo(ItemStatus.READY_FOR_REVIEW);
	}

	@Test
	void approvalRequiresReadyForReview() {
		Item item = new Item(null, CREATED);

		assertThatThrownBy(() -> item.approve(Set.of(OLX), LATER))
				.isInstanceOf(IllegalStatusTransitionException.class);
		assertThat(item.getListings()).noneMatch(Listing::isSelected);
	}

	@Test
	void staysApprovedUntilEverySelectedMarketplaceIsListed() {
		Item item = readyForReview();
		item.approve(Set.of(OLX, VINTED), LATER);

		item.recordListing(OLX, "https://www.olx.pl/d/oferta/x", LATER);

		assertThat(item.getStatus()).isEqualTo(ItemStatus.APPROVED);
		assertThat(item.listing(OLX).orElseThrow().getUrl()).isEqualTo("https://www.olx.pl/d/oferta/x");
		assertThat(item.listing(OLX).orElseThrow().getListedAt()).isEqualTo(LATER);

		item.recordListing(VINTED, "https://www.vinted.pl/items/1", LATER);

		assertThat(item.getStatus()).isEqualTo(ItemStatus.LISTED);
	}

	@Test
	void becomesListedWhenOnlySelectedMarketplaceIsListed() {
		Item item = readyForReview();
		item.approve(Set.of(VINTED), LATER);

		item.recordListing(VINTED, "https://www.vinted.pl/items/1", LATER);

		assertThat(item.getStatus()).isEqualTo(ItemStatus.LISTED);
	}

	@Test
	void cannotRecordListingOnUnselectedMarketplace() {
		Item item = readyForReview();
		item.approve(Set.of(VINTED), LATER);

		assertThatThrownBy(() -> item.recordListing(OLX, "https://www.olx.pl/d/oferta/x", LATER))
				.isInstanceOf(IllegalStateException.class);
		assertThat(item.listing(OLX).orElseThrow().isListed()).isFalse();
	}

	@Test
	void cannotRecordListingBeforeApproval() {
		Item item = readyForReview();

		assertThatThrownBy(() -> item.recordListing(OLX, "https://www.olx.pl/d/oferta/x", LATER))
				.isInstanceOf(IllegalStateException.class);
	}

	private static Item readyForReview() {
		Item item = new Item(null, CREATED);
		item.transitionTo(ItemStatus.PROCESSING, CREATED);
		item.transitionTo(ItemStatus.READY_FOR_REVIEW, CREATED);
		return item;
	}

}
