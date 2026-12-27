package com.clutterseller.item;

import java.util.Map;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.util.Assert;
import org.springframework.validation.annotation.Validated;

/**
 * What the listing form of each marketplace accepts and how it words its options.
 */
@Validated
@ConfigurationProperties("clutter")
public record MarketplaceProperties(@NotNull Map<Marketplace, @Valid Form> marketplaces) {

	/**
	 * Listing form of one marketplace.
	 * @param conditions label of every condition
	 * @param packageSizes label of every parcel size
	 */
	public record Form(@Positive int titleMaxLength, @Positive int descriptionMaxLength,
			@NotNull Map<ItemCondition, String> conditions, @NotNull Map<PackageSize, String> packageSizes) {

		public Form {
			requireAll(ItemCondition.values(), conditions, "conditions");
			requireAll(PackageSize.values(), packageSizes, "package-sizes");
		}

	}

	public MarketplaceProperties {
		requireAll(Marketplace.values(), marketplaces, "marketplaces");
	}

	private static <E extends Enum<E>> void requireAll(E[] keys, Map<E, ?> values, String name) {
		for (E key : keys) {
			Assert.state(values != null && values.containsKey(key),
					() -> "Missing configuration of " + key + " in clutter.marketplaces: " + name);
		}
	}

	public Form form(Marketplace marketplace) {
		return marketplaces.get(marketplace);
	}

	/** Length of a title that fits everywhere. */
	public int commonTitleMaxLength() {
		return marketplaces.values().stream().mapToInt(Form::titleMaxLength).min().orElseThrow();
	}

	/** Length of a description that fits everywhere. */
	public int commonDescriptionMaxLength() {
		return marketplaces.values().stream().mapToInt(Form::descriptionMaxLength).min().orElseThrow();
	}

}
