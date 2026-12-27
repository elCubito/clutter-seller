package com.clutterseller.item;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/**
 * An item's presence on one selected {@link Marketplace}, from selection through publication to closing.
 *
 * <p>Allowed transitions:
 * <pre>
 * PENDING -&gt; ACTIVE   {@link #publish}
 * ACTIVE  -&gt; CLOSED   {@link #close}, {@link #sell}
 * CLOSED  -&gt; ACTIVE   {@link #resume} unless sold, {@link #undoSale} if sold
 * </pre>
 *
 * <p>Part of the {@link Item} aggregate: created, changed and deleted only through its item, which also checks the
 * rules that concern more than one listing.
 */
@Entity
@Table(name = "listing")
public class Listing {

	static final int URL_MAX_LENGTH = 2048;

	@Id
	private UUID id;

	// Owning side of the Item <-> Listing association: this field maps the listing.item_id foreign key.
	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "item_id", nullable = false, updatable = false)
	private Item item;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, updatable = false, length = 16)
	private Marketplace marketplace;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 16)
	private ListingStatus status;

	@Column(name = "listed_at")
	private Instant listedAt;

	@Column(length = Marketplace.URL_MAX_LENGTH)
	private String url;

	@Column(name = "closed_at")
	private Instant closedAt;

	@Enumerated(EnumType.STRING)
	@Column(name = "close_reason", length = 16)
	private CloseReason closeReason;

	/** In PLN; optional even for a sale. */
	@Column(name = "sold_price", precision = 10, scale = 2)
	private BigDecimal soldPrice;

	protected Listing() {
		// for JPA
	}

	Listing(Item item, Marketplace marketplace) {
		this.id = UUID.randomUUID();
		this.item = Objects.requireNonNull(item);
		this.marketplace = Objects.requireNonNull(marketplace);
		this.status = ListingStatus.PENDING;
	}

	void publish(String url, Instant now) {
		require(status == ListingStatus.PENDING, "published");
		activate(url, now);
	}

	/** Ends the listing without a sale. */
	void close(CloseReason reason, Instant now) {
		if (reason == CloseReason.SOLD) {
			throw new IllegalArgumentException("A sale has to be recorded as such, not as a mere closing");
		}
		close(reason, null, now);
	}

	/**
	 * Ends the listing with a sale.
	 * @param price price in PLN or null when not given
	 */
	void sell(BigDecimal price, Instant now) {
		if (price != null && (price.signum() <= 0 || price.stripTrailingZeros().scale() > 2)) {
			throw new IllegalArgumentException("Sold price must be positive and have at most two decimal places");
		}
		close(CloseReason.SOLD, price, now);
	}

	private void close(CloseReason reason, BigDecimal price, Instant now) {
		Objects.requireNonNull(reason);
		Objects.requireNonNull(now);
		require(status == ListingStatus.ACTIVE, "closed");
		this.status = ListingStatus.CLOSED;
		this.closeReason = reason;
		this.soldPrice = price;
		this.closedAt = now;
	}

	/** Offers the item again after the listing expired or was withdrawn. */
	void resume(String url, Instant now) {
		require(status == ListingStatus.CLOSED && !isSold(), "resumed");
		activate(url, now);
	}

	/** Corrects the link of an active listing. */
	void changeUrl(String url) {
		require(status == ListingStatus.ACTIVE, "given another link");
		this.url = marketplace.requireListingUrl(url);
	}

	/** Reverts a sale recorded by mistake; the listing continues as if nothing happened. */
	void undoSale() {
		require(isSold(), "reverted to unsold");
		this.status = ListingStatus.ACTIVE;
		clearCloseData();
	}

	private void activate(String url, Instant now) {
		this.url = marketplace.requireListingUrl(url);
		this.listedAt = Objects.requireNonNull(now);
		this.status = ListingStatus.ACTIVE;
		clearCloseData();
	}

	private void clearCloseData() {
		this.closedAt = null;
		this.closeReason = null;
		this.soldPrice = null;
	}

	private void require(boolean allowed, String operation) {
		if (!allowed) {
			String state = isSold() ? "sold" : status.toString();
			throw new IllegalListingOperationException(
					marketplace + " listing is " + state + " and cannot be " + operation);
		}
	}

	public UUID getId() {
		return id;
	}

	public Marketplace getMarketplace() {
		return marketplace;
	}

	public ListingStatus getStatus() {
		return status;
	}

	public boolean isSold() {
		return closeReason == CloseReason.SOLD;
	}

	public Instant getListedAt() {
		return listedAt;
	}

	public String getUrl() {
		return url;
	}

	public Instant getClosedAt() {
		return closedAt;
	}

	public CloseReason getCloseReason() {
		return closeReason;
	}

	public BigDecimal getSoldPrice() {
		return soldPrice;
	}

	@Override
	public boolean equals(Object o) {
		return this == o || (o instanceof Listing other && id.equals(other.getId()));
	}

	@Override
	public int hashCode() {
		return id.hashCode();
	}

}
