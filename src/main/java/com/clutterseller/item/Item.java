package com.clutterseller.item;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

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
 * have dedicated methods ({@link #failGeneration}, {@link #approve}). {@code LISTED}, {@code SOLD} and
 * {@code ARCHIVED} are never set directly but follow from the state of the listings.
 */
@Entity
@Table(name = "item")
public class Item {

	public static final int NOTE_MAX_LENGTH = 1000;

	private static final Set<ItemStatus> DEDICATED_TARGETS =
			Set.of(ItemStatus.GENERATION_FAILED, ItemStatus.APPROVED, ItemStatus.LISTED, ItemStatus.SOLD,
					ItemStatus.ARCHIVED);

	/** Statuses that follow from the listings. In any other status the item is a draft being prepared. */
	private static final Set<ItemStatus> AFTER_APPROVAL =
			Set.of(ItemStatus.APPROVED, ItemStatus.LISTED, ItemStatus.SOLD, ItemStatus.ARCHIVED);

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

	// One per selected marketplace. Inverse side (mappedBy): Listing.item owns the foreign key.
	// Listings live and die with their item.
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
	 * Approves the item for listing on the given marketplaces. When it was approved before, listings that are
	 * already published stay, whether their marketplace is given or not; only unpublished ones can be dropped.
	 * @throws IllegalArgumentException when there would be no listing at all
	 * @throws IllegalStatusTransitionException when the item is not ready for review
	 */
	public void approve(Set<Marketplace> marketplaces, Instant now) {
		if (marketplaces.isEmpty() && listings.stream().allMatch(Item::isPending)) {
			throw new IllegalArgumentException("At least one marketplace must be selected");
		}
		changeStatus(ItemStatus.APPROVED, now);
		listings.removeIf(listing -> isPending(listing) && !marketplaces.contains(listing.getMarketplace()));
		for (Marketplace marketplace : marketplaces) {
			if (listing(marketplace).isEmpty()) {
				listings.add(new Listing(this, marketplace));
			}
		}
		updateStatusFromListings(now);
	}

	/**
	 * Records that the owner published the item on a selected marketplace.
	 * @throws InvalidListingUrlException when the link does not belong to the marketplace
	 * @throws IllegalListingOperationException when the listing is not waiting to be published
	 */
	public void recordListing(Marketplace marketplace, String url, Instant now) {
		requireNotSold();
		changeListing(marketplace, now, listing -> listing.publish(url, now));
	}

	/**
	 * Records a sale. Other active listings of the item stay active until the owner closes them on the marketplace.
	 * @param price price in PLN or null when not given
	 * @throws IllegalListingOperationException when the listing is not active or the item is already sold
	 */
	public void recordSale(Marketplace marketplace, BigDecimal price, Instant now) {
		requireNotSold();
		changeListing(marketplace, now, listing -> listing.sell(price, now));
	}

	/**
	 * Reverts a sale recorded by mistake.
	 * @throws IllegalListingOperationException when the listing is not closed as sold
	 */
	public void undoSale(Marketplace marketplace, Instant now) {
		changeListing(marketplace, now, Listing::undoSale);
	}

	/**
	 * Records that a listing ended without a sale.
	 * @throws IllegalArgumentException when the reason is {@code SOLD}; see {@link #recordSale}
	 * @throws IllegalListingOperationException when the listing is not active
	 */
	public void closeListing(Marketplace marketplace, CloseReason reason, Instant now) {
		changeListing(marketplace, now, listing -> listing.close(reason, now));
	}

	/**
	 * Records that the item is offered again after its listing expired or was withdrawn.
	 * @throws InvalidListingUrlException when the link does not belong to the marketplace
	 * @throws IllegalListingOperationException when the listing is not closed or the item is sold
	 */
	public void resumeListing(Marketplace marketplace, String url, Instant now) {
		requireNotSold();
		changeListing(marketplace, now, listing -> listing.resume(url, now));
	}

	private void requireNotSold() {
		if (status == ItemStatus.SOLD) {
			throw new IllegalListingOperationException("The item is already sold");
		}
	}

	private void changeListing(Marketplace marketplace, Instant now, Consumer<Listing> change) {
		if (!AFTER_APPROVAL.contains(status)) {
			throw new IllegalListingOperationException("The item must be approved first, it is " + status);
		}
		change.accept(listing(marketplace).orElseThrow(
				() -> new IllegalListingOperationException(marketplace + " is not selected for this item")));
		updateStatusFromListings(now);
	}

	private void updateStatusFromListings(Instant now) {
		ItemStatus target = statusFromListings();
		if (target != status) {
			changeStatus(target, now);
		}
		// Also without a status change, so that the item's version guards changes of its listings.
		this.updatedAt = Objects.requireNonNull(now);
	}

	private ItemStatus statusFromListings() {
		if (listings.stream().anyMatch(Listing::isSold)) {
			return ItemStatus.SOLD;
		}
		if (listings.stream().anyMatch(Item::isPending)) {
			return ItemStatus.APPROVED;
		}
		boolean anyActive = listings.stream().anyMatch(listing -> listing.getStatus() == ListingStatus.ACTIVE);
		return anyActive ? ItemStatus.LISTED : ItemStatus.ARCHIVED;
	}

	private static boolean isPending(Listing listing) {
		return listing.getStatus() == ListingStatus.PENDING;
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
