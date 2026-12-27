package com.clutterseller.photo;

import java.time.Duration;
import java.util.UUID;

import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Serves photo files. Everything else about photos goes through the item they belong to.
 */
@RestController
@RequestMapping("/api/items/{itemId}/photos/{photoId}")
class PhotoController {

	// A stored photo never changes under the same id, so browsers may keep it without asking again.
	private static final CacheControl CACHE = CacheControl.maxAge(Duration.ofDays(365)).cachePrivate().immutable();

	private final PhotoService photoService;

	PhotoController(PhotoService photoService) {
		this.photoService = photoService;
	}

	@GetMapping
	ResponseEntity<Resource> full(@PathVariable UUID itemId, @PathVariable UUID photoId) {
		return jpeg(photoService.load(itemId, photoId, PhotoVariant.FULL));
	}

	@GetMapping("/thumbnail")
	ResponseEntity<Resource> thumbnail(@PathVariable UUID itemId, @PathVariable UUID photoId) {
		return jpeg(photoService.load(itemId, photoId, PhotoVariant.THUMBNAIL));
	}

	private static ResponseEntity<Resource> jpeg(Resource resource) {
		return ResponseEntity.ok().contentType(MediaType.IMAGE_JPEG).cacheControl(CACHE).body(resource);
	}

}
