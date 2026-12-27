package com.clutterseller.item;

import java.util.UUID;

/** The owner has recorded that an item is listed on a marketplace. */
public record ListingPublished(UUID itemId, Marketplace marketplace) {
}
