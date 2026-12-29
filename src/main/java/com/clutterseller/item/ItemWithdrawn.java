package com.clutterseller.item;

import java.util.UUID;

/** An item is not to be listed any more, at least for now: it was taken back for editing, sold or deleted. */
public record ItemWithdrawn(UUID itemId) {
}
