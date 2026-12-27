package com.clutterseller.pricing;

import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

import com.clutterseller.item.FailureReason;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * Search for offers similar to one item. Refers to the item only by id, because it belongs to another module.
 */
@Entity
@Table(name = "price_research")
class PriceResearch {

	@Id
	@Column(name = "item_id")
	private UUID itemId;

	// Null until the first save; see Item.
	@Version
	private Long version;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 16)
	private PriceResearchStatus status;

	@Enumerated(EnumType.STRING)
	@Column(name = "failure_reason", length = 32)
	private FailureReason failureReason;

	@JdbcTypeCode(SqlTypes.JSON)
	@Column(nullable = false)
	private List<Offer> offers;

	@Column(name = "updated_at", nullable = false)
	private Instant updatedAt;

	protected PriceResearch() {
		// for JPA
	}

	PriceResearch(UUID itemId, Instant now) {
		this.itemId = Objects.requireNonNull(itemId);
		this.offers = List.of();
		request(now);
	}

	/** Queues the search for a new draft. Offers found for the previous one may be of a different thing. */
	void restart(Instant now) {
		request(now);
		this.offers = List.of();
	}

	/** Queues the search again; offers found before stay until there are new ones. */
	final void request(Instant now) {
		change(PriceResearchStatus.PENDING, null, now);
	}

	void complete(List<Offer> found, Instant now) {
		change(PriceResearchStatus.DONE, null, now);
		this.offers = List.copyOf(found);
	}

	void fail(FailureReason reason, Instant now) {
		change(PriceResearchStatus.FAILED, Objects.requireNonNull(reason), now);
	}

	private void change(PriceResearchStatus newStatus, FailureReason reason, Instant now) {
		this.status = newStatus;
		this.failureReason = reason;
		this.updatedAt = Objects.requireNonNull(now);
	}

	UUID getItemId() {
		return itemId;
	}

	PriceResearchStatus getStatus() {
		return status;
	}

	Optional<FailureReason> getFailureReason() {
		return Optional.ofNullable(failureReason);
	}

	List<Offer> getOffers() {
		return offers;
	}

	Instant getUpdatedAt() {
		return updatedAt;
	}

}
