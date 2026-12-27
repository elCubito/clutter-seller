package com.clutterseller.item;

/**
 * Why AI generation failed; present only when the item is {@link ItemStatus#GENERATION_FAILED}.
 */
public enum FailureReason {

	INVALID_OUTPUT,
	TIMEOUT,
	RATE_LIMITED

}
