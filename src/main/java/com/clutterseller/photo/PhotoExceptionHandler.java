package com.clutterseller.photo;

import com.clutterseller.photo.InvalidPhotoException.Reason;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * Maps photo exceptions to RFC 9457 problem responses, whichever controller they come from.
 */
@RestControllerAdvice
class PhotoExceptionHandler {

	private static final Logger log = LoggerFactory.getLogger(PhotoExceptionHandler.class);

	@ExceptionHandler
	ProblemDetail handle(InvalidPhotoException e) {
		HttpStatus status = switch (e.reason()) {
			case UNSUPPORTED_FORMAT -> HttpStatus.UNSUPPORTED_MEDIA_TYPE;
			case TOO_MANY_PIXELS -> HttpStatus.CONTENT_TOO_LARGE;
			case UNREADABLE -> HttpStatus.BAD_REQUEST;
		};
		if (e.reason() == Reason.UNREADABLE) {
			// The original is not kept, so the log is the only way to find out why a photo was not readable.
			log.warn("Photo {} rejected as unreadable", e.photoIndex(), e);
		}
		else {
			log.info("Photo {} rejected: {}", e.photoIndex(), e.getMessage());
		}
		ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, e.getMessage());
		problem.setProperty("reason", e.reason());
		problem.setProperty("photoIndex", e.photoIndex());
		return problem;
	}

	@ExceptionHandler
	ProblemDetail handle(PhotoStorageException e) {
		log.error("Photo storage failed", e);
		return ProblemDetail.forStatusAndDetail(HttpStatus.INTERNAL_SERVER_ERROR,
				"Photo files could not be read or saved on the server");
	}

	@ExceptionHandler
	ProblemDetail handle(InvalidPhotoOrderException e) {
		return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, e.getMessage());
	}

	@ExceptionHandler
	ProblemDetail handle(PhotoNotFoundException e) {
		return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, e.getMessage());
	}

}
