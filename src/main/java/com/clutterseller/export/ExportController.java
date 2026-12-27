package com.clutterseller.export;

import java.util.List;
import java.util.UUID;

import com.clutterseller.item.Marketplace;
import com.clutterseller.photo.PhotoService;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * API for the browser extension. Marking an item as listed is the same operation as in the UI, so it uses
 * {@code POST /api/items/{id}/listings/{marketplace}/publication}.
 */
@RestController
@RequestMapping("/api/export/items")
class ExportController {

	/** Enough for both marketplaces, and small enough to pass from the extension to the page. */
	private static final int PHOTO_MAX_DIMENSION = 1600;

	private final ExportService exportService;

	private final PhotoService photoService;

	ExportController(ExportService exportService, PhotoService photoService) {
		this.exportService = exportService;
		this.photoService = photoService;
	}

	@GetMapping
	List<ExportItem> list() {
		return exportService.findPending();
	}

	@GetMapping("/{id}")
	ExportPayload payload(@PathVariable UUID id, @RequestParam Marketplace target) {
		return exportService.payload(id, target);
	}

	@GetMapping(path = "/{id}/photos/{photoId}", produces = MediaType.IMAGE_JPEG_VALUE)
	byte[] photo(@PathVariable UUID id, @PathVariable UUID photoId) {
		return photoService.loadScaled(id, photoId, PHOTO_MAX_DIMENSION);
	}

	@ExceptionHandler
	ProblemDetail handle(NotPendingException e) {
		return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, e.getMessage());
	}

}
