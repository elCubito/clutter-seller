package com.clutterseller.item;

import java.util.UUID;

/**
 * Published when AI has written a new draft, within the transaction that stores it.
 */
public record DraftGenerated(UUID itemId) {
}
