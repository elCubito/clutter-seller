package com.clutterseller.item;

import java.util.UUID;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Records what the owner did on the marketplaces. Used by the UI and by the browser extension.
 */
@RestController
@RequestMapping("/api/items/{itemId}/listings/{marketplace}")
class ListingController {

	private final ListingService listingService;

	ListingController(ListingService listingService) {
		this.listingService = listingService;
	}

	@PostMapping("/publication")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void publish(@PathVariable UUID itemId, @PathVariable Marketplace marketplace, @Valid @RequestBody Link link) {
		listingService.publish(itemId, marketplace, link.url());
	}

	record Link(@NotBlank @Size(max = Listing.URL_MAX_LENGTH) String url) {
	}

}
