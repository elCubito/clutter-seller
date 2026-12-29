package com.clutterseller.item;

import java.util.UUID;

/** The owner has decided not to list an item on a marketplace where it was still waiting. */
public record ListingDropped(UUID itemId, Marketplace marketplace) {
}
