package com.clutterseller.ai;

import com.clutterseller.item.FailureReason;

/**
 * Thrown when AI gives no usable result.
 */
public class AiException extends RuntimeException {

	private final FailureReason reason;

	public AiException(FailureReason reason, String message) {
		this(reason, message, null);
	}

	public AiException(FailureReason reason, String message, Throwable cause) {
		super(message, cause);
		this.reason = reason;
	}

	public FailureReason reason() {
		return reason;
	}

}
