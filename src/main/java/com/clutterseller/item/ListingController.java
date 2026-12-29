package com.clutterseller.item;

import java.math.BigDecimal;
import java.util.UUID;

import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Records what the owner did on the marketplaces.
 */
@RestController
@RequestMapping("/api/items/{itemId}/listings/{marketplace}")
class ListingController {

	private final ListingService listingService;

	ListingController(ListingService listingService) {
		this.listingService = listingService;
	}

	@PutMapping
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void add(@PathVariable UUID itemId, @PathVariable Marketplace marketplace) {
		listingService.add(itemId, marketplace);
	}

	@DeleteMapping
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void drop(@PathVariable UUID itemId, @PathVariable Marketplace marketplace) {
		listingService.drop(itemId, marketplace);
	}

	@PostMapping("/publication")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void publish(@PathVariable UUID itemId, @PathVariable Marketplace marketplace, @Valid @RequestBody Link link) {
		listingService.publish(itemId, marketplace, link.url());
	}

	@PutMapping("/url")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void changeUrl(@PathVariable UUID itemId, @PathVariable Marketplace marketplace, @Valid @RequestBody Link link) {
		listingService.changeUrl(itemId, marketplace, link.url());
	}

	@PostMapping("/sale")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void sell(@PathVariable UUID itemId, @PathVariable Marketplace marketplace, @Valid @RequestBody Sale sale) {
		listingService.sell(itemId, marketplace, sale.price());
	}

	@DeleteMapping("/sale")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void undoSale(@PathVariable UUID itemId, @PathVariable Marketplace marketplace) {
		listingService.undoSale(itemId, marketplace);
	}

	@PostMapping("/closure")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void close(@PathVariable UUID itemId, @PathVariable Marketplace marketplace, @Valid @RequestBody Closure closure) {
		listingService.close(itemId, marketplace, closure.reason());
	}

	@PostMapping("/resumption")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void resume(@PathVariable UUID itemId, @PathVariable Marketplace marketplace, @Valid @RequestBody Link link) {
		listingService.resume(itemId, marketplace, link.url());
	}

	/** The price is optional. */
	record Sale(@Positive @Digits(integer = 8, fraction = 2) BigDecimal price) {
	}

	record Closure(@NotNull CloseReason reason) {

		@AssertTrue(message = "a sale has an endpoint of its own")
		boolean isWithoutSale() {
			return reason != CloseReason.SOLD;
		}

	}

	record Link(@NotBlank @Size(max = Listing.URL_MAX_LENGTH) String url) {
	}

}
