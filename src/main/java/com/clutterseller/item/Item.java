package com.clutterseller.item;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

/**
 * An item being sold; aggregate root for its {@link Listing}s.
 *
 * <p>Every status change goes through {@link ItemStatusTransitions}. Transitions that carry extra data or guards
 * have dedicated methods ({@link #failGeneration}, {@link #approve}); {@link ItemStatus#LISTED} is never set
 * directly but follows from {@link #recordListing}.
 */
@Entity
@Table(name = "item")
public class Item {

	public static final int NOTE_MAX_LENGTH = 1000;

	private static final Set<ItemStatus> DEDICATED_TARGETS =
			Set.of(ItemStatus.GENERATION_FAILED, ItemStatus.APPROVED, ItemStatus.LISTED);

	// Assigned in the constructor, so the id is known before the first save (e.g. for photo directories).
	@Id
	private UUID id;

	// Null until the first save, which is how Spring Data tells a new entity with an assigned id from an
	// existing one (persist instead of merge). Also enables optimistic locking.
	@Version
	private Long version;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 32)
	private ItemStatus status;

	@Enumerated(EnumType.STRING)
	@Column(name = "failure_reason", length = 32)
	private FailureReason failureReason;

	@Column(length = NOTE_MAX_LENGTH)
	private String note;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	@Column(name = "updated_at", nullable = false)
	private Instant updatedAt;

	// Inverse side (mappedBy): Listing.item owns the foreign key. Listings live and die with their item.
	@OneToMany(mappedBy = "item", cascade = CascadeType.ALL, orphanRemoval = true)
	private List<Listing> listings = new ArrayList<>();

	protected Item() {
		// for JPA
	}

	public Item(String note, Instant now) {
		if (note != null && note.length() > NOTE_MAX_LENGTH) {
			throw new IllegalArgumentException("Note is longer than " + NOTE_MAX_LENGTH + " characters");
		}
		this.id = UUID.randomUUID();
		this.status = ItemStatus.NEW;
		this.note = note;
		this.createdAt = Objects.requireNonNull(now);
		this.updatedAt = now;
		for (Marketplace marketplace : Marketplace.values()) {
			listings.add(new Listing(this, marketplace));
		}
	}

	/**
	 * Moves to a status that needs no extra data: {@code PROCESSING} or {@code READY_FOR_REVIEW}.
	 * Clears the failure reason when leaving {@code GENERATION_FAILED}.
	 * @throws IllegalArgumentException for targets that have a dedicated method
	 * @throws IllegalStatusTransitionException when the transition is not allowed
	 */
	public void transitionTo(ItemStatus target, Instant now) {
		if (DEDICATED_TARGETS.contains(target)) {
			throw new IllegalArgumentException(target + " has a dedicated method and cannot be set directly");
		}
		changeStatus(target, now);
		this.failureReason = null;
	}

	/**
	 * Records that AI generation failed.
	 * @throws IllegalStatusTransitionException when the item is not being processed
	 */
	public void failGeneration(FailureReason reason, Instant now) {
		Objects.requireNonNull(reason);
		changeStatus(ItemStatus.GENERATION_FAILED, now);
		this.failureReason = reason;
	}

	/**
	 * Approves the item for listing on exactly the given marketplaces.
	 * @throws IllegalArgumentException when no marketplace is given
	 * @throws IllegalStatusTransitionException when the item is not ready for review
	 */
	public void approve(Set<Marketplace> marketplaces, Instant now) {
		if (marketplaces.isEmpty()) {
			throw new IllegalArgumentException("At least one marketplace must be selected");
		}
		changeStatus(ItemStatus.APPROVED, now);
		listings.forEach(listing -> listing.select(marketplaces.contains(listing.getMarketplace())));
	}

	/**
	 * Records that the item was published on a selected marketplace. Once every selected marketplace is listed,
	 * the item becomes {@code LISTED}.
	 * @throws IllegalStateException when the item is not approved or the marketplace is not selected
	 */
	public void recordListing(Marketplace marketplace, String url, Instant listedAt) {
		if (status != ItemStatus.APPROVED) {
			throw new IllegalStateException("Only approved items can be listed, item is " + status);
		}
		Listing listing = listing(marketplace).orElseThrow();
		if (!listing.isSelected()) {
			throw new IllegalStateException(marketplace + " is not selected for this item");
		}
		listing.markListed(url, listedAt);
		this.updatedAt = listedAt;
		boolean allSelectedListed = listings.stream().filter(Listing::isSelected).allMatch(Listing::isListed);
		if (allSelectedListed) {
			changeStatus(ItemStatus.LISTED, listedAt);
		}
	}

	private void changeStatus(ItemStatus target, Instant now) {
		ItemStatusTransitions.check(status, target);
		this.status = target;
		this.updatedAt = Objects.requireNonNull(now);
	}

	public UUID getId() {
		return id;
	}

	public ItemStatus getStatus() {
		return status;
	}

	public Optional<FailureReason> getFailureReason() {
		return Optional.ofNullable(failureReason);
	}

	public Optional<String> getNote() {
		return Optional.ofNullable(note);
	}

	public Instant getCreatedAt() {
		return createdAt;
	}

	public Instant getUpdatedAt() {
		return updatedAt;
	}

	public List<Listing> getListings() {
		return Collections.unmodifiableList(listings);
	}

	public Optional<Listing> listing(Marketplace marketplace) {
		return listings.stream().filter(listing -> listing.getMarketplace() == marketplace).findFirst();
	}

	@Override
	public boolean equals(Object o) {
		// instanceof + getter (not getClass()/field) so that Hibernate proxies compare correctly.
		return this == o || (o instanceof Item other && id.equals(other.getId()));
	}

	@Override
	public int hashCode() {
		return id.hashCode();
	}

}
