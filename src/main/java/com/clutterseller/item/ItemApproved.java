package com.clutterseller.item;

import java.util.Set;
import java.util.UUID;

/**
 * An item is ready to be listed.
 * @param wanted marketplaces whose forms the owner asked to have filled in when sending the photos; may be empty
 */
public record ItemApproved(UUID itemId, Set<Marketplace> wanted) {
}
