package com.clutterseller.item;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.stream.Collectors;

import com.clutterseller.item.ListingOverview.Entry;
import com.clutterseller.item.ListingOverview.Expiry;
import com.clutterseller.photo.PhotoDetails;
import com.clutterseller.photo.PhotoService;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Use cases around the listings of an item. The rules are in {@link Item}.
 */
@Service
public class ListingService {

	private static final Locale POLISH = Locale.of("pl");

	private final ItemRepository items;

	private final PhotoService photoService;

	private final MarketplaceProperties properties;

	private final ApplicationEventPublisher events;

	private final Clock clock;

	ListingService(ItemRepository items, PhotoService photoService, MarketplaceProperties properties,
			ApplicationEventPublisher events, Clock clock) {
		this.items = items;
		this.photoService = photoService;
		this.properties = properties;
		this.events = events;
		this.clock = clock;
	}

	/** Records that the item is published on a marketplace. */
	@Transactional
	public void publish(UUID itemId, Marketplace marketplace, String url) {
		change(itemId, (item, now) -> item.recordListing(marketplace, url, now));
		events.publishEvent(new ListingPublished(itemId, marketplace));
	}

	/** Gives up listing the item on a marketplace where it has not been published. */
	@Transactional
	public void drop(UUID itemId, Marketplace marketplace) {
		change(itemId, (item, now) -> item.dropMarketplace(marketplace, now));
		events.publishEvent(new ListingDropped(itemId, marketplace));
	}

	/** Has an approved item listed on one more marketplace. */
	@Transactional
	public void add(UUID itemId, Marketplace marketplace) {
		change(itemId, (item, now) -> item.addMarketplace(marketplace, now));
	}

	/** Corrects the link of an active listing. */
	@Transactional
	public void changeUrl(UUID itemId, Marketplace marketplace, String url) {
		change(itemId, (item, now) -> item.changeListingUrl(marketplace, url, now));
	}

	/**
	 * Records a sale.
	 * @param price price in PLN or null when not given
	 */
	@Transactional
	public void sell(UUID itemId, Marketplace marketplace, BigDecimal price) {
		change(itemId, (item, now) -> item.recordSale(marketplace, price, now));
		events.publishEvent(new ItemWithdrawn(itemId));
	}

	@Transactional
	public void undoSale(UUID itemId, Marketplace marketplace) {
		change(itemId, (item, now) -> item.undoSale(marketplace, now));
	}

	/** Records the end of a listing without a sale. */
	@Transactional
	public void close(UUID itemId, Marketplace marketplace, CloseReason reason) {
		change(itemId, (item, now) -> item.closeListing(marketplace, reason, now));
	}

	/** Records that the item is offered again on the same marketplace. */
	@Transactional
	public void resume(UUID itemId, Marketplace marketplace, String url) {
		change(itemId, (item, now) -> item.resumeListing(marketplace, url, now));
	}

	/**
	 * Returns one tab of "My listings", newest first, and the sizes of all of them.
	 * @param marketplace only this marketplace or null for all
	 * @param title only items whose title contains this text, in any case
	 */
	@Transactional(readOnly = true)
	public ListingOverview overview(ListingView view, Marketplace marketplace, String title) {
		// Filtered in memory: titles are part of the draft document, and one person has at most hundreds of listings.
		String wanted = title.strip().toLowerCase(POLISH);
		List<Item> found = items.findPublished().stream()
				.filter(item -> titleOf(item).toLowerCase(POLISH).contains(wanted))
				.toList();
		Map<UUID, List<PhotoDetails>> photos = photoService.findByItems(found.stream().map(Item::getId).toList());
		Instant now = clock.instant();
		Map<ListingView, List<Entry>> views = found.stream()
				.flatMap(item -> item.getListings().stream()
						.filter(listing -> listing.getStatus() != ListingStatus.PENDING)
						.filter(listing -> marketplace == null || listing.getMarketplace() == marketplace)
						.map(listing -> entry(item, listing, photos.getOrDefault(item.getId(), List.of()), now)))
				.sorted(Comparator.comparing(ListingService::lastEvent).reversed())
				.collect(Collectors.groupingBy(Entry::view));
		Map<ListingView, Long> counts = new EnumMap<>(ListingView.class);
		for (ListingView each : ListingView.values()) {
			counts.put(each, (long) views.getOrDefault(each, List.of()).size());
		}
		return new ListingOverview(counts, views.getOrDefault(view, List.of()));
	}

	private Entry entry(Item item, Listing listing, List<PhotoDetails> photos, Instant now) {
		boolean active = listing.getStatus() == ListingStatus.ACTIVE;
		ListingView view = !active ? ListingView.CLOSED
				: item.getStatus() == ItemStatus.SOLD ? ListingView.TO_CLOSE : ListingView.ACTIVE;
		Instant end = active ? now : listing.getClosedAt();
		return new Entry(item.getId(), item.getStatus(), titleOf(item), item.getPrice().orElse(null),
				photos.isEmpty() ? null : photos.getFirst().id(), listing.getMarketplace(), view, listing.getUrl(),
				listing.getListedAt(), Duration.between(listing.getListedAt(), end).toDays(),
				view == ListingView.ACTIVE ? expiry(listing, now) : null, listing.getClosedAt(),
				listing.getCloseReason(), listing.getSoldPrice());
	}

	private Expiry expiry(Listing listing, Instant now) {
		Integer validity = properties.form(listing.getMarketplace()).validityDays();
		if (validity == null) {
			return null;
		}
		Instant end = listing.getListedAt().plus(Duration.ofDays(validity));
		if (!now.isBefore(end)) {
			return Expiry.EXPIRED;
		}
		Integer warning = properties.expiryWarningDays();
		return warning != null && !now.isBefore(end.minus(Duration.ofDays(warning))) ? Expiry.SOON : null;
	}

	private static Instant lastEvent(Entry entry) {
		return entry.closedAt() != null ? entry.closedAt() : entry.listedAt();
	}

	private static String titleOf(Item item) {
		return item.getDraft().map(Draft::title).orElse("");
	}

	private void change(UUID itemId, BiConsumer<Item, Instant> change) {
		change.accept(items.findById(itemId).orElseThrow(() -> new ItemNotFoundException(itemId)), clock.instant());
	}

}
