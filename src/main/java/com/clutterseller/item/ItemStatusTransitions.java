package com.clutterseller.item;

import java.util.Objects;
import java.util.Set;

/**
 * The single place in the code that defines which {@link ItemStatus} transitions are allowed.
 *
 * <p>Allowed transitions (see CLAUDE.md):
 * <pre>
 * NEW               -&gt; PROCESSING         AI job taken from the queue
 * PROCESSING        -&gt; READY_FOR_REVIEW   valid AI result
 * PROCESSING        -&gt; GENERATION_FAILED  invalid JSON / timeout / rate limit
 * GENERATION_FAILED -&gt; PROCESSING         retry
 * READY_FOR_REVIEW  -&gt; PROCESSING         "regenerate"
 * READY_FOR_REVIEW  -&gt; APPROVED           approval with at least one selected marketplace
 * APPROVED          -&gt; READY_FOR_REVIEW   edit after approval
 * APPROVED          -&gt; LISTED             computed: published on every selected marketplace, maybe because the
 *                                            unpublished one was dropped
 * APPROVED          -&gt; SOLD               computed: sold before it was published everywhere
 * APPROVED          -&gt; ARCHIVED           computed: the only unpublished marketplace dropped while the other
 *                                            listing is closed
 * LISTED            -&gt; SOLD               computed: a listing closed as sold
 * LISTED            -&gt; ARCHIVED           computed: every listing closed, none as sold
 * LISTED            -&gt; APPROVED           computed: one more marketplace added
 * ARCHIVED          -&gt; LISTED             computed: listing resumed
 * ARCHIVED          -&gt; APPROVED           computed: one more marketplace added
 * SOLD              -&gt; LISTED             computed: sale undone
 * SOLD              -&gt; APPROVED           computed: sale undone, one marketplace still unpublished
 * </pre>
 * Every other pair, including a status to itself, is illegal.
 *
 * <p>This class only knows statuses. Guards that need more data (e.g. "at least one selected
 * marketplace") live in {@link Item}.
 */
public final class ItemStatusTransitions {

	private ItemStatusTransitions() {
	}

	/**
	 * Returns whether an item may move from {@code from} to {@code to}.
	 */
	public static boolean isAllowed(ItemStatus from, ItemStatus to) {
		Objects.requireNonNull(to);
		return allowedTargets(from).contains(to);
	}

	/**
	 * Returns the statuses reachable from {@code from} in one step; an unmodifiable, possibly empty set.
	 */
	public static Set<ItemStatus> allowedTargets(ItemStatus from) {
		// Exhaustive switch without a default: adding a status will not compile until its transitions are defined.
		return switch (from) {
			case NEW, GENERATION_FAILED -> Set.of(ItemStatus.PROCESSING);
			case PROCESSING -> Set.of(ItemStatus.READY_FOR_REVIEW, ItemStatus.GENERATION_FAILED);
			case READY_FOR_REVIEW -> Set.of(ItemStatus.PROCESSING, ItemStatus.APPROVED);
			case APPROVED -> Set.of(ItemStatus.READY_FOR_REVIEW, ItemStatus.LISTED, ItemStatus.SOLD,
					ItemStatus.ARCHIVED);
			case LISTED -> Set.of(ItemStatus.SOLD, ItemStatus.ARCHIVED, ItemStatus.APPROVED);
			case SOLD -> Set.of(ItemStatus.LISTED, ItemStatus.APPROVED);
			case ARCHIVED -> Set.of(ItemStatus.LISTED, ItemStatus.APPROVED);
		};
	}

	/**
	 * Does nothing when the transition is allowed.
	 * @throws IllegalStatusTransitionException when it is not
	 */
	public static void check(ItemStatus from, ItemStatus to) {
		if (!isAllowed(from, to)) {
			throw new IllegalStatusTransitionException(from, to);
		}
	}

}
