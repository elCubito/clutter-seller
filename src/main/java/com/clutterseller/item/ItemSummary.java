package com.clutterseller.item;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import com.clutterseller.photo.PhotoDetails;

/**
 * An item on the list.
 *
 * @param title null until AI generates a draft
 * @param price null until the owner sets it
 * @param wantedMarketplaces see {@link ItemDetails}
 * @param mainPhotoId photo at position 0
 */
public record ItemSummary(UUID id, ItemStatus status, String title, BigDecimal price, String note,
		Set<Marketplace> wantedMarketplaces, Instant createdAt, int photoCount, UUID mainPhotoId) {

	static ItemSummary of(Item item, List<PhotoDetails> photos) {
		return new ItemSummary(item.getId(), item.getStatus(), item.getDraft().map(Draft::title).orElse(null),
				item.getPrice().orElse(null), item.getNote().orElse(null), item.getWantedMarketplaces(),
				item.getCreatedAt(), photos.size(), photos.isEmpty() ? null : photos.getFirst().id());
	}

}
