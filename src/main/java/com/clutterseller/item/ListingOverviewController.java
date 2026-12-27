package com.clutterseller.item;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Listings of all items, for "My listings".
 */
@RestController
@RequestMapping("/api/listings")
class ListingOverviewController {

	private final ListingService listingService;

	ListingOverviewController(ListingService listingService) {
		this.listingService = listingService;
	}

	/**
	 * @param marketplace only this marketplace, all when missing
	 * @param title only items whose title contains this text
	 */
	@GetMapping
	ListingOverview list(@RequestParam(defaultValue = "ACTIVE") ListingView view,
			@RequestParam(required = false) Marketplace marketplace, @RequestParam(defaultValue = "") String title) {
		return listingService.overview(view, marketplace, title);
	}

}
