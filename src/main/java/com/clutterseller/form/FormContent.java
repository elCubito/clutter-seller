package com.clutterseller.form;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;

import com.clutterseller.form.FormFillingException.Reason;
import com.clutterseller.item.CategorySuggestion;
import com.clutterseller.item.Draft;
import com.clutterseller.item.ItemDetails;
import com.clutterseller.item.ItemStatus;
import com.clutterseller.item.ListingStatus;
import com.clutterseller.item.Marketplace;
import com.clutterseller.item.MarketplaceProperties;
import com.clutterseller.item.PackageSize;
import com.clutterseller.photo.PhotoDetails;

/**
 * Values of an item for the form of one marketplace. As long as they stay the same, a filled-in form is up to
 * date.
 * @param condition in the words of the marketplace
 * @param categories suggested paths, the most likely first
 * @param photoIds in display order
 */
record FormContent(String title, String description, BigDecimal price, String condition, PackageSize packageSize,
		Map<String, String> attributes, List<List<String>> categories, List<UUID> photoIds) {

	/**
	 * @throws FormFillingException when the item does not wait to be listed there
	 */
	static FormContent of(ItemDetails item, Marketplace marketplace, MarketplaceProperties.Form form) {
		if (!isPending(item, marketplace)) {
			throw new FormFillingException(Reason.NOT_PENDING,
					"Item " + item.id() + " is not waiting to be listed on " + marketplace);
		}
		Draft draft = item.draft();
		return new FormContent(TextLimit.apply(draft.title(), form.titleMaxLength()),
				TextLimit.apply(draft.description(), form.descriptionMaxLength()), item.price(),
				form.conditions().get(draft.condition()), draft.packageSize(), draft.attributes(),
				categories(draft.categories().get(marketplace)), item.photos().stream().map(PhotoDetails::id).toList());
	}

	/** Whether the item waits to be listed on the marketplace. */
	static boolean isPending(ItemDetails item, Marketplace marketplace) {
		return item.status() == ItemStatus.APPROVED && item.listings().stream()
				.anyMatch(listing -> listing.marketplace() == marketplace && listing.status() == ListingStatus.PENDING);
	}

	/** Short text that is different for a different content. */
	String fingerprint() {
		// 80 and 80.00 are the same price.
		FormContent normalized = new FormContent(title, description, price.stripTrailingZeros(), condition, packageSize,
				attributes, categories, photoIds);
		try {
			byte[] hash = MessageDigest.getInstance("SHA-256")
					.digest(normalized.toString().getBytes(StandardCharsets.UTF_8));
			return HexFormat.of().formatHex(hash);
		}
		catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException("Every Java platform has SHA-256", e);
		}
	}

	private static List<List<String>> categories(CategorySuggestion suggestion) {
		if (suggestion == null) {
			return List.of();
		}
		return Stream.concat(Stream.of(suggestion.path()), suggestion.alternatives().stream())
				.filter(path -> !path.isEmpty())
				.toList();
	}

}
