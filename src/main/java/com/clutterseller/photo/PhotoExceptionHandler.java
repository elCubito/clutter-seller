package com.clutterseller.photo;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * Maps photo exceptions to RFC 9457 problem responses, whichever controller they come from.
 */
@RestControllerAdvice
class PhotoExceptionHandler {

	@ExceptionHandler
	ProblemDetail handle(InvalidPhotoException e) {
		HttpStatus status = switch (e.reason()) {
			case UNSUPPORTED_FORMAT -> HttpStatus.UNSUPPORTED_MEDIA_TYPE;
			case TOO_MANY_PIXELS -> HttpStatus.CONTENT_TOO_LARGE;
			case UNREADABLE -> HttpStatus.BAD_REQUEST;
		};
		return ProblemDetail.forStatusAndDetail(status, e.getMessage());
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
