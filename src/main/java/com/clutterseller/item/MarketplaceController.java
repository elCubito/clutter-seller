package com.clutterseller.item;

import java.util.List;
import java.util.stream.Stream;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Tells the UI what the marketplaces accept.
 */
@RestController
@RequestMapping("/api/marketplaces")
class MarketplaceController {

	private final MarketplaceProperties properties;

	MarketplaceController(MarketplaceProperties properties) {
		this.properties = properties;
	}

	@GetMapping
	List<MarketplaceLimits> list() {
		return Stream.of(Marketplace.values()).map(marketplace -> {
			MarketplaceProperties.Form form = properties.form(marketplace);
			return new MarketplaceLimits(marketplace, form.titleMaxLength(), form.descriptionMaxLength());
		}).toList();
	}

	record MarketplaceLimits(Marketplace marketplace, int titleMaxLength, int descriptionMaxLength) {
	}

}
