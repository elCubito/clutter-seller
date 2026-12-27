package com.clutterseller.item;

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
 * An item's presence on one {@link Marketplace}: whether the owner selected it and, once published, when and where.
 *
 * <p>Part of the {@link Item} aggregate: created, changed and deleted only through its item.
 */
@Entity
@Table(name = "listing")
public class Listing {

	@Id
	private UUID id;

	// Owning side of the Item <-> Listing association: this field maps the listing.item_id foreign key.
	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "item_id", nullable = false, updatable = false)
	private Item item;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, updatable = false, length = 16)
	private Marketplace marketplace;

	@Column(nullable = false)
	private boolean selected;

	@Column(name = "listed_at")
	private Instant listedAt;

	@Column(length = 2048)
	private String url;

	protected Listing() {
		// for JPA
	}

	Listing(Item item, Marketplace marketplace) {
		this.id = UUID.randomUUID();
		this.item = Objects.requireNonNull(item);
		this.marketplace = Objects.requireNonNull(marketplace);
	}

	void select(boolean selected) {
		this.selected = selected;
	}

	void markListed(String url, Instant listedAt) {
		this.url = Objects.requireNonNull(url);
		this.listedAt = Objects.requireNonNull(listedAt);
	}

	public UUID getId() {
		return id;
	}

	public Marketplace getMarketplace() {
		return marketplace;
	}

	public boolean isSelected() {
		return selected;
	}

	public boolean isListed() {
		return listedAt != null;
	}

	public Instant getListedAt() {
		return listedAt;
	}

	public String getUrl() {
		return url;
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
