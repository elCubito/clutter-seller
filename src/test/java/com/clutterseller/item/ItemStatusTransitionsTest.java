package com.clutterseller.item;

import static com.clutterseller.item.ItemStatus.APPROVED;
import static com.clutterseller.item.ItemStatus.ARCHIVED;
import static com.clutterseller.item.ItemStatus.GENERATION_FAILED;
import static com.clutterseller.item.ItemStatus.LISTED;
import static com.clutterseller.item.ItemStatus.NEW;
import static com.clutterseller.item.ItemStatus.PROCESSING;
import static com.clutterseller.item.ItemStatus.READY_FOR_REVIEW;
import static com.clutterseller.item.ItemStatus.SOLD;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNoException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Arrays;
import java.util.Set;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * Specification of the transition table from CLAUDE.md. The expected table is written out here on purpose,
 * independently of the implementation, so that the test cannot share a mistake with it.
 */
class ItemStatusTransitionsTest {

	private static final Set<Transition> ALLOWED = Set.of(
			new Transition(NEW, PROCESSING),
			new Transition(PROCESSING, READY_FOR_REVIEW),
			new Transition(PROCESSING, GENERATION_FAILED),
			new Transition(GENERATION_FAILED, PROCESSING),
			new Transition(READY_FOR_REVIEW, PROCESSING),
			new Transition(READY_FOR_REVIEW, APPROVED),
			new Transition(APPROVED, READY_FOR_REVIEW),
			new Transition(APPROVED, LISTED),
			new Transition(APPROVED, SOLD),
			new Transition(APPROVED, ARCHIVED),
			new Transition(LISTED, SOLD),
			new Transition(LISTED, ARCHIVED),
			new Transition(LISTED, APPROVED),
			new Transition(ARCHIVED, LISTED),
			new Transition(ARCHIVED, APPROVED),
			new Transition(SOLD, LISTED),
			new Transition(SOLD, APPROVED));

	static Stream<Transition> allowed() {
		return ALLOWED.stream();
	}

	static Stream<Transition> disallowed() {
		return allPairs().filter(transition -> !ALLOWED.contains(transition));
	}

	@ParameterizedTest(name = "{0}")
	@MethodSource("allowed")
	void allowsTransitionFromTable(Transition transition) {
		assertThat(ItemStatusTransitions.isAllowed(transition.from(), transition.to())).isTrue();
		assertThatNoException().isThrownBy(() -> ItemStatusTransitions.check(transition.from(), transition.to()));
	}

	@ParameterizedTest(name = "{0}")
	@MethodSource("disallowed")
	void rejectsTransitionNotInTable(Transition transition) {
		assertThat(ItemStatusTransitions.isAllowed(transition.from(), transition.to())).isFalse();
		assertThatThrownBy(() -> ItemStatusTransitions.check(transition.from(), transition.to()))
				.isInstanceOfSatisfying(IllegalStatusTransitionException.class, e -> {
					assertThat(e.from()).isEqualTo(transition.from());
					assertThat(e.to()).isEqualTo(transition.to());
				})
				.hasMessageContaining(transition.from().name())
				.hasMessageContaining(transition.to().name());
	}

	@ParameterizedTest
	@EnumSource(ItemStatus.class)
	void allowedTargetsMatchTable(ItemStatus from) {
		ItemStatus[] expected = ALLOWED.stream()
				.filter(transition -> transition.from() == from)
				.map(Transition::to)
				.toArray(ItemStatus[]::new);

		assertThat(ItemStatusTransitions.allowedTargets(from)).containsExactlyInAnyOrder(expected);
	}

	@Test
	void allowedTargetsCannotBeModified() {
		Set<ItemStatus> targets = ItemStatusTransitions.allowedTargets(NEW);

		assertThatThrownBy(() -> targets.add(APPROVED)).isInstanceOf(UnsupportedOperationException.class);
	}

	@Test
	void rejectsNullStatuses() {
		assertThatThrownBy(() -> ItemStatusTransitions.isAllowed(null, PROCESSING))
				.isInstanceOf(NullPointerException.class);
		assertThatThrownBy(() -> ItemStatusTransitions.isAllowed(NEW, null))
				.isInstanceOf(NullPointerException.class);
	}

	@Test
	void tableCoversEveryPairExactlyOnce() {
		// Guards the test itself: 8 x 8 = 64 pairs, 17 allowed, 47 disallowed (including X -> X).
		assertThat(allowed().count() + disallowed().count()).isEqualTo(64);
		assertThat(disallowed().count()).isEqualTo(47);
	}

	private static Stream<Transition> allPairs() {
		return Arrays.stream(ItemStatus.values())
				.flatMap(from -> Arrays.stream(ItemStatus.values()).map(to -> new Transition(from, to)));
	}

	record Transition(ItemStatus from, ItemStatus to) {

		@Override
		public String toString() {
			return from + " -> " + to;
		}

	}

}
