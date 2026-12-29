package com.clutterseller.item;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * Maps item exceptions to RFC 9457 problem responses.
 */
@RestControllerAdvice
class ItemExceptionHandler {

	@ExceptionHandler
	ProblemDetail handle(ItemNotFoundException e) {
		return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, e.getMessage());
	}

	@ExceptionHandler
	ProblemDetail handle(ApprovalException e) {
		return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, e.getMessage());
	}

	@ExceptionHandler
	ProblemDetail handle(InvalidListingUrlException e) {
		return withReason(HttpStatus.BAD_REQUEST, "INVALID_URL", e.getMessage());
	}

	@ExceptionHandler
	ProblemDetail handle(OnlyMarketplaceException e) {
		return withReason(HttpStatus.CONFLICT, "ONLY_MARKETPLACE", e.getMessage());
	}

	@ExceptionHandler
	ProblemDetail handle(DataIntegrityViolationException e) {
		if (String.valueOf(e.getMessage()).contains("listing_url_uk")) {
			return withReason(HttpStatus.CONFLICT, "DUPLICATE_URL", "Another listing already has this link");
		}
		throw e;
	}

	/** The reason lets a client show its own message. */
	private static ProblemDetail withReason(HttpStatus status, String reason, String detail) {
		ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
		problem.setProperty("reason", reason);
		return problem;
	}

	@ExceptionHandler({ IllegalStatusTransitionException.class, IllegalListingOperationException.class })
	ProblemDetail handleConflict(IllegalStateException e) {
		return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, e.getMessage());
	}

	@ExceptionHandler
	ProblemDetail handle(OptimisticLockingFailureException e) {
		return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT,
				"The item was changed by someone else in the meantime; reload it and try again");
	}

}
