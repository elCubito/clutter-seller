package com.clutterseller.item;

import java.math.BigDecimal;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

@RestController
@RequestMapping("/api/items")
class ItemController {

	private final ItemService itemService;

	private final GenerationService generationService;

	ItemController(ItemService itemService, GenerationService generationService) {
		this.itemService = itemService;
		this.generationService = generationService;
	}

	/** {@code marketplaces} are those where the item should be listed without a review. */
	@PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
	ResponseEntity<ItemDetails> create(@RequestPart List<MultipartFile> photos,
			@RequestParam(required = false) @Size(max = Item.NOTE_MAX_LENGTH) String note,
			@RequestParam(defaultValue = "") Set<Marketplace> marketplaces) {
		ItemDetails created = itemService.create(StringUtils.hasText(note) ? note.strip() : null, marketplaces, photos);
		var location = ServletUriComponentsBuilder.fromCurrentRequestUri()
				.path("/{id}")
				.buildAndExpand(created.id())
				.toUri();
		return ResponseEntity.created(location).body(created);
	}

	@GetMapping
	List<ItemSummary> list() {
		return itemService.findAll();
	}

	@GetMapping("/{id}")
	ItemDetails get(@PathVariable UUID id) {
		return itemService.get(id);
	}

	@DeleteMapping("/{id}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void delete(@PathVariable UUID id) {
		itemService.delete(id);
	}

	/** Asks AI for a new draft; the result shows up later in the item itself. */
	@PostMapping("/{id}/generation")
	@ResponseStatus(HttpStatus.ACCEPTED)
	void generate(@PathVariable UUID id) {
		generationService.request(id);
	}

	@PutMapping("/{id}/draft")
	DraftVersion edit(@PathVariable UUID id, @Valid @RequestBody DraftUpdate update) {
		return new DraftVersion(itemService.edit(id, update.version(), update.draft(), update.price()));
	}

	@PostMapping("/{id}/approval")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void approve(@PathVariable UUID id, @Valid @RequestBody Approval approval) {
		itemService.approve(id, approval.marketplaces());
	}

	/** The owner wants to review an item that would be approved automatically. */
	@DeleteMapping("/{id}/automatic-approval")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void leaveToOwner(@PathVariable UUID id) {
		itemService.leaveToOwner(id);
	}

	/** Takes the item back for editing. */
	@DeleteMapping("/{id}/approval")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void reopen(@PathVariable UUID id) {
		itemService.reopen(id);
	}

	@PutMapping("/{id}/photos/order")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void reorderPhotos(@PathVariable UUID id, @Valid @RequestBody PhotoOrder order) {
		itemService.reorderPhotos(id, order.photoIds());
	}

	/**
	 * {@code version} is the one the edited draft was loaded with. The price may be missing until the item is approved.
	 */
	record DraftUpdate(@NotNull Long version, @NotNull Draft draft,
			@Positive @Digits(integer = 8, fraction = 2) BigDecimal price) {
	}

	/** To be sent with the next edit. */
	record DraftVersion(long version) {
	}

	record Approval(@NotNull Set<@NotNull Marketplace> marketplaces) {
	}

	record PhotoOrder(@NotNull List<@NotNull UUID> photoIds) {
	}

}
