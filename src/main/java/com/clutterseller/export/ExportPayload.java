package com.clutterseller.export;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import com.clutterseller.item.Marketplace;

/**
 * Values for the listing form of one marketplace, worded the way the form words them.
 * @param categoryPath suggestion, empty when there is none
 * @param photos in display order
 */
public record ExportPayload(UUID itemId, Marketplace marketplace, String title, String description, BigDecimal price,
		String condition, String packageSize, List<Attribute> attributes, List<String> categoryPath,
		List<List<String>> categoryAlternatives, List<Photo> photos) {

	public record Attribute(String label, String value) {
	}

	/**
	 * A photo to download.
	 * @param url path on this server
	 */
	public record Photo(String fileName, String url) {
	}

}
