package com.clutterseller.export;

import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;

import com.clutterseller.item.CategorySuggestion;
import com.clutterseller.item.Draft;
import com.clutterseller.item.ItemDetails;
import com.clutterseller.item.ItemDetails.ListingDetails;
import com.clutterseller.item.ItemService;
import com.clutterseller.item.ItemStatus;
import com.clutterseller.item.ListingStatus;
import com.clutterseller.item.Marketplace;
import com.clutterseller.item.MarketplaceProperties;
import com.clutterseller.photo.PhotoDetails;
import org.springframework.stereotype.Service;

/**
 * Prepares approved items for the forms of the marketplaces.
 */
@Service
public class ExportService {

	private final ItemService itemService;

	private final MarketplaceProperties marketplaces;

	ExportService(ItemService itemService, MarketplaceProperties marketplaces) {
		this.itemService = itemService;
		this.marketplaces = marketplaces;
	}

	List<ExportItem> findPending() {
		return itemService.findAllDetails(ItemStatus.APPROVED).stream()
				.map(item -> new ExportItem(item.id(), item.draft().title(), item.price(), item.photos().getFirst().id(),
						pending(item)))
				.toList();
	}

	/**
	 * Values for the form of a marketplace where the item still waits to be listed.
	 * @throws NotPendingException when it does not wait there
	 */
	public ExportPayload payload(UUID itemId, Marketplace marketplace) {
		ItemDetails item = itemService.get(itemId);
		if (item.status() != ItemStatus.APPROVED || !pending(item).contains(marketplace)) {
			throw new NotPendingException(itemId, marketplace);
		}
		Draft draft = item.draft();
		MarketplaceProperties.Form form = marketplaces.form(marketplace);
		CategorySuggestion category = draft.categories().getOrDefault(marketplace,
				new CategorySuggestion(List.of(), List.of()));
		return new ExportPayload(itemId, marketplace, TextLimit.apply(draft.title(), form.titleMaxLength()),
				TextLimit.apply(draft.description(), form.descriptionMaxLength()), item.price(),
				form.conditions().get(draft.condition()), form.packageSizes().get(draft.packageSize()),
				draft.attributes().entrySet().stream()
						.map(attribute -> new ExportPayload.Attribute(attribute.getKey(), attribute.getValue()))
						.toList(),
				category.path(), category.alternatives(), photos(item));
	}

	private static List<Marketplace> pending(ItemDetails item) {
		return item.listings().stream()
				.filter(listing -> listing.status() == ListingStatus.PENDING)
				.map(ListingDetails::marketplace)
				.toList();
	}

	private static List<ExportPayload.Photo> photos(ItemDetails item) {
		List<PhotoDetails> photos = item.photos();
		return IntStream.range(0, photos.size())
				.mapToObj(index -> new ExportPayload.Photo("photo-" + (index + 1) + ".jpg",
						"/api/export/items/" + item.id() + "/photos/" + photos.get(index).id()))
				.toList();
	}

}
