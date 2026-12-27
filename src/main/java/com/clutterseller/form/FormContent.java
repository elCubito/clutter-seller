package com.clutterseller.form;

import java.math.BigDecimal;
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
import com.clutterseller.photo.PhotoDetails;

/**
 * Values of an item for the form of one marketplace. Two equal contents mean that a filled-in form is still up to date.
 * @param condition in the words of the marketplace
 * @param categories suggested paths, the most likely first
 * @param photoIds in display order
 */
record FormContent(String title, String description, BigDecimal price, String condition, Map<String, String> attributes,
		List<List<String>> categories, List<UUID> photoIds) {

	/**
	 * @throws FormFillingException when the item does not wait to be listed there
	 */
	static FormContent of(ItemDetails item, Marketplace marketplace, MarketplaceProperties.Form form) {
		boolean pending = item.status() == ItemStatus.APPROVED && item.listings().stream()
				.anyMatch(listing -> listing.marketplace() == marketplace && listing.status() == ListingStatus.PENDING);
		if (!pending) {
			throw new FormFillingException(Reason.NOT_PENDING,
					"Item " + item.id() + " is not waiting to be listed on " + marketplace);
		}
		Draft draft = item.draft();
		return new FormContent(TextLimit.apply(draft.title(), form.titleMaxLength()),
				TextLimit.apply(draft.description(), form.descriptionMaxLength()), item.price(),
				form.conditions().get(draft.condition()), draft.attributes(),
				categories(draft.categories().get(marketplace)), item.photos().stream().map(PhotoDetails::id).toList());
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
