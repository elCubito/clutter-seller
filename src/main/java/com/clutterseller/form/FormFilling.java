package com.clutterseller.form;

import java.util.List;

import com.clutterseller.item.FailureReason;

/**
 * State of filling in one form.
 * @param supported whether the application can fill in this form at all
 * @param status null when it has not been tried since the application started
 * @param failureReason present when AI itself failed
 * @param toCheck remarks for the owner
 */
record FormFilling(boolean supported, Status status, FailureReason failureReason, List<String> toCheck) {

	enum Status {
		RUNNING, FILLED, LOGIN_REQUIRED, FAILED,

		/** The owner stopped it, so the form may be filled in partly. */
		STOPPED,

		/** The form was filled in, but the item has been changed since then. */
		OUTDATED
	}

	static FormFilling none(boolean supported) {
		return new FormFilling(supported, null, null, List.of());
	}

	static FormFilling of(Status status, List<String> toCheck) {
		return new FormFilling(true, status, null, toCheck);
	}

	static FormFilling failed(FailureReason reason) {
		return new FormFilling(true, Status.FAILED, reason, List.of());
	}

}
