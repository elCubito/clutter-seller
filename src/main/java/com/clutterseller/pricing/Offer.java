package com.clutterseller.pricing;

import java.math.BigDecimal;
import java.net.URI;
import java.util.Objects;

/**
 * An offer similar to the item, found on the web.
 * @param price asking price in PLN, without delivery
 * @param condition as described by the seller, or null
 * @param source name of the site
 * @param url http or https link
 */
public record Offer(String title, BigDecimal price, String condition, String source, String url) {

	public Offer {
		Objects.requireNonNull(title, "title");
		Objects.requireNonNull(source, "source");
		if (price == null || price.signum() <= 0) {
			throw new IllegalArgumentException("Price must be positive: " + price);
		}
		// Shown as a link, so it must not be e.g. a javascript: address made up by a hostile page.
		String scheme = URI.create(Objects.requireNonNull(url, "url")).getScheme();
		if (!"https".equalsIgnoreCase(scheme) && !"http".equalsIgnoreCase(scheme)) {
			throw new IllegalArgumentException("Not a web address: " + url);
		}
	}

}
