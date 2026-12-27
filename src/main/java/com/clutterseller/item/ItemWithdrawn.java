package com.clutterseller.item;

import java.util.UUID;

/** The owner has taken an item back for editing or deleted it, so it must not be listed as it was. */
public record ItemWithdrawn(UUID itemId) {
}
