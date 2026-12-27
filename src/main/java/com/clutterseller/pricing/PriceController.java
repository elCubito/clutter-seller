package com.clutterseller.pricing;

import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/items/{itemId}/prices")
class PriceController {

	private final PriceResearchService service;

	PriceController(PriceResearchService service) {
		this.service = service;
	}

	/** Answers 204 when nobody has asked for prices yet. */
	@GetMapping
	ResponseEntity<PriceDetails> get(@PathVariable UUID itemId) {
		return service.find(itemId).map(ResponseEntity::ok).orElseGet(() -> ResponseEntity.noContent().build());
	}

	/** Asks AI to look for similar offers; the result shows up later. */
	@PostMapping
	@ResponseStatus(HttpStatus.ACCEPTED)
	void request(@PathVariable UUID itemId) {
		service.request(itemId);
	}

	@ExceptionHandler
	ProblemDetail handle(MissingDraftException e) {
		return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, e.getMessage());
	}

}
