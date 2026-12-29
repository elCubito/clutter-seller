package com.clutterseller.form;

import java.util.UUID;

import com.clutterseller.item.Marketplace;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/items/{id}/listings/{marketplace}/form")
class FormController {

	private final FormFillingService service;

	FormController(FormFillingService service) {
		this.service = service;
	}

	@GetMapping
	FormFilling find(@PathVariable UUID id, @PathVariable Marketplace marketplace) {
		return service.find(id, marketplace);
	}

	@PostMapping
	@ResponseStatus(HttpStatus.ACCEPTED)
	void start(@PathVariable UUID id, @PathVariable Marketplace marketplace,
			@RequestParam(defaultValue = "false") boolean repeat) {
		service.start(id, marketplace, repeat);
	}

	@DeleteMapping
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void stop(@PathVariable UUID id, @PathVariable Marketplace marketplace) {
		service.stop(id, marketplace);
	}

	@ExceptionHandler
	ProblemDetail handle(FormFillingException e) {
		ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, e.getMessage());
		problem.setProperty("reason", e.reason());
		return problem;
	}

}
