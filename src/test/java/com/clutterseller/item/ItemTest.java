package com.clutterseller.item;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/**
 * Domain behaviour of {@link Item}. Most tests rely on {@link ItemStatusTransitions}; the transition table itself
 * is covered exhaustively in {@link ItemStatusTransitionsTest}, listings in {@link ItemListingsTest}.
 */
class ItemTest {

	private static final Instant CREATED = Instant.parse("2026-11-01T10:00:00Z");

	private static final Instant LATER = Instant.parse("2026-11-01T11:00:00Z");

	@Test
	void newItemStartsAsNewWithoutListings() {
		Item item = new Item("Kurtka", CREATED);

		assertThat(item.getStatus()).isEqualTo(ItemStatus.NEW);
		assertThat(item.getFailureReason()).isEmpty();
		assertThat(item.getCreatedAt()).isEqualTo(CREATED);
		assertThat(item.getUpdatedAt()).isEqualTo(CREATED);
		assertThat(item.getListings()).isEmpty();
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

		assertThatThrownBy(() -> item.completeGeneration(Drafts.JACKET, LATER))
				.isInstanceOf(IllegalStatusTransitionException.class);
		assertThat(item.getStatus()).isEqualTo(ItemStatus.NEW);
		assertThat(item.getUpdatedAt()).isEqualTo(CREATED);
	}

	@ParameterizedTest
	@EnumSource(names = { "READY_FOR_REVIEW", "GENERATION_FAILED", "APPROVED", "LISTED", "SOLD", "ARCHIVED" })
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

}
