package com.clutterseller.export;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import com.clutterseller.item.Marketplace;

/**
 * An item waiting to be listed.
 * @param pending marketplaces where it is not listed yet
 */
record ExportItem(UUID id, String title, BigDecimal price, UUID mainPhotoId, List<Marketplace> pending) {
}
