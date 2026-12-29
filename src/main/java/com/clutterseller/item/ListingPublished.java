package com.clutterseller.item;

import java.util.UUID;

/** It has been recorded that an item is listed on a marketplace. */
public record ListingPublished(UUID itemId, Marketplace marketplace) {
}
