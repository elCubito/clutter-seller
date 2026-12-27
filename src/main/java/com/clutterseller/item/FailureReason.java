package com.clutterseller.item;

/**
 * Why AI generation failed; present only when the item is {@link ItemStatus#GENERATION_FAILED}.
 */
public enum FailureReason {

	/** AI answered, but not with a usable draft. */
	INVALID_OUTPUT,

	TIMEOUT,

	/** Usage limit of the subscription; retried automatically after a while. */
	RATE_LIMITED,

	/** AI could not be asked at all: missing or expired login, no connection, service outage. */
	UNAVAILABLE

}
