package com.clutterseller.form;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** All forms at once; {@link FormController} is about one of them. */
@RestController
@RequestMapping("/api/forms")
class FormOverviewController {

	private final FormFillingService service;

	FormOverviewController(FormFillingService service) {
		this.service = service;
	}

	@GetMapping
	FormOverview overview() {
		return service.overview();
	}

	/** Also stops the form that is being filled in. */
	@PostMapping("/pause")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void pause() {
		service.pause();
	}

	@DeleteMapping("/pause")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void resume() {
		service.resume();
	}

}
