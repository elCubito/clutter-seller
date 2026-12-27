package com.clutterseller.item;

import java.util.Map;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.util.Assert;
import org.springframework.validation.annotation.Validated;

/**
 * What the listing form of each marketplace accepts.
 */
@Validated
@ConfigurationProperties("clutter")
public record MarketplaceProperties(@NotNull Map<Marketplace, @Valid Limits> marketplaces) {

	public record Limits(@Positive int titleMaxLength, @Positive int descriptionMaxLength) {
	}

	public MarketplaceProperties {
		for (Marketplace marketplace : Marketplace.values()) {
			Assert.state(marketplaces != null && marketplaces.containsKey(marketplace),
					() -> "Missing clutter.marketplaces configuration of " + marketplace);
		}
	}

	/** Length of a title that fits everywhere. */
	public int commonTitleMaxLength() {
		return marketplaces.values().stream().mapToInt(Limits::titleMaxLength).min().orElseThrow();
	}

	/** Length of a description that fits everywhere. */
	public int commonDescriptionMaxLength() {
		return marketplaces.values().stream().mapToInt(Limits::descriptionMaxLength).min().orElseThrow();
	}

}
