package com.clutterseller.form;

import java.util.List;

import com.clutterseller.item.FailureReason;

/**
 * State of filling in one form.
 * @param supported whether the application can fill in this form at all
 * @param status null when nobody has asked for it
 * @param url link of the listing; null until it is recorded
 * @param failureReason present when AI itself failed
 * @param toCheck remarks for the owner
 * @param paused whether the queue is paused
 */
record FormFilling(boolean supported, Status status, String url, FailureReason failureReason,
		List<String> toCheck, boolean paused) {

	enum Status {

		QUEUED, RUNNING,

		/** Published. The remarks wait for the owner, and the link too when AI did not see it. */
		PUBLISHED,

		/** Filled in, but not published. */
		FILLED,

		LOGIN_REQUIRED, FAILED,

		/** The owner or a restart interrupted it. The form may be filled in partly or even published. */
		STOPPED,

		/** The form was filled in, but the item has been changed since then. Computed, never stored. */
		OUTDATED

	}

}
