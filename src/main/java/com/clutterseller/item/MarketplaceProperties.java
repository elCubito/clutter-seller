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
 *
 * @param expiryWarningDays how long before its end a listing is marked; null for no such marking
 */
@Validated
@ConfigurationProperties("clutter")
public record MarketplaceProperties(@NotNull Map<Marketplace, @Valid Form> marketplaces,
		@Positive Integer expiryWarningDays) {

	/**
	 * Listing form of one marketplace.
	 * @param titleMinLength null when there is no such limit, like descriptionMinLength
	 * @param conditions label of every condition
	 * @param validityDays how long a listing lasts; null when unknown, then nothing is marked as expired
	 */
	public record Form(@Positive Integer titleMinLength, @Positive int titleMaxLength,
			@Positive Integer descriptionMinLength, @Positive int descriptionMaxLength,
			@NotNull Map<ItemCondition, String> conditions, @Positive Integer validityDays) {

		public Form {
			titleMinLength = titleMinLength == null ? 1 : titleMinLength;
			descriptionMinLength = descriptionMinLength == null ? 1 : descriptionMinLength;
			requireAll(ItemCondition.values(), conditions, "conditions");
		}

		/** Whether the texts are long enough. Too long ones can be shortened. */
		boolean accepts(Draft draft) {
			return draft.title().length() >= titleMinLength && draft.description().length() >= descriptionMinLength;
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

	/** Length of a title that is enough everywhere. */
	public int commonTitleMinLength() {
		return marketplaces.values().stream().mapToInt(Form::titleMinLength).max().orElseThrow();
	}

	/** Length of a description that is enough everywhere. */
	public int commonDescriptionMinLength() {
		return marketplaces.values().stream().mapToInt(Form::descriptionMinLength).max().orElseThrow();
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
