package com.clutterseller.photo;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

/**
 * Metadata of a stored, already sanitized photo (JPEG without EXIF). The image itself lives on disk.
 *
 * <p>Refers to its item by id only: items and photos are separate aggregates in separate modules, so there is no
 * JPA association between them. The database still enforces the relation with a foreign key.
 */
@Entity
@Table(name = "photo")
public class Photo {

	@Id
	private UUID id;

	@Version
	private Long version;

	@Column(name = "item_id", nullable = false, updatable = false)
	private UUID itemId;

	/** Order within the item; 0 is the main photo. */
	@Column(nullable = false)
	private int position;

	@Column(name = "size_bytes", nullable = false, updatable = false)
	private long sizeBytes;

	@Column(nullable = false, updatable = false)
	private int width;

	@Column(nullable = false, updatable = false)
	private int height;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	protected Photo() {
		// for JPA
	}

	Photo(UUID id, UUID itemId, int position, long sizeBytes, int width, int height, Instant createdAt) {
		if (position < 0) {
			throw new IllegalArgumentException("Position must not be negative");
		}
		this.id = Objects.requireNonNull(id);
		this.itemId = Objects.requireNonNull(itemId);
		this.position = position;
		this.sizeBytes = sizeBytes;
		this.width = width;
		this.height = height;
		this.createdAt = Objects.requireNonNull(createdAt);
	}

	void moveTo(int position) {
		if (position < 0) {
			throw new IllegalArgumentException("Position must not be negative");
		}
		this.position = position;
	}

	public UUID getId() {
		return id;
	}

	public UUID getItemId() {
		return itemId;
	}

	public int getPosition() {
		return position;
	}

	public long getSizeBytes() {
		return sizeBytes;
	}

	public int getWidth() {
		return width;
	}

	public int getHeight() {
		return height;
	}

	public Instant getCreatedAt() {
		return createdAt;
	}

	@Override
	public boolean equals(Object o) {
		return this == o || (o instanceof Photo other && id.equals(other.getId()));
	}

	@Override
	public int hashCode() {
		return id.hashCode();
	}

}
