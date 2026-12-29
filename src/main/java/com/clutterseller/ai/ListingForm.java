package com.clutterseller.ai;

import java.math.BigDecimal;
import java.net.URI;
import java.util.List;
import java.util.Map;

import com.clutterseller.item.Marketplace;
import com.clutterseller.item.PackageSize;

/**
 * What to put into the form for a new listing.
 * @param address page with the form
 * @param condition in the words of the marketplace
 * @param categories suggested paths, the most likely first
 * @param photos JPEG files in display order
 */
public record ListingForm(Marketplace marketplace, URI address, String title, String description, BigDecimal price,
		String condition, PackageSize packageSize, Map<String, String> attributes, List<List<String>> categories,
		List<byte[]> photos) {
}
