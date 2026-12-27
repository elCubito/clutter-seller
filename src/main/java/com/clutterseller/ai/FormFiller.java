package com.clutterseller.ai;

import java.util.List;

/**
 * Fills in the form for a new listing in the browser of the owner. Never publishes it.
 */
public interface FormFiller {

	/**
	 * Returns when the form is ready to be checked by the owner, which takes a minute or more.
	 * @throws AiException when AI could not work at all
	 */
	Result fill(ListingForm form);

	/**
	 * What became of the form.
	 * @param toCheck remarks in Polish for the owner
	 */
	record Result(Outcome outcome, List<String> toCheck) {
	}

	enum Outcome {

		FILLED,

		/** The marketplace wants the owner to log in or to prove that they are human. */
		LOGIN_REQUIRED,

		FAILED

	}

}
