package com.clutterseller.ai;

import java.util.List;

/**
 * Fills in the form for a new listing in the browser of the owner and publishes it.
 */
public interface FormFiller {

	/**
	 * Returns when the listing is published or cannot be, which takes a minute or more.
	 * @throws AiException when AI could not work at all
	 */
	Result fill(ListingForm form);

	/**
	 * What became of the form.
	 * @param url address of the published listing; null when it is not published or AI did not see the address
	 * @param toCheck remarks in Polish for the owner
	 */
	record Result(Outcome outcome, String url, List<String> toCheck) {
	}

	enum Outcome {

		/** Published, or at least possibly, so another attempt could add a second listing. */
		PUBLISHED,

		/** Filled in, but not published, for a reason given in the remarks. */
		FILLED,

		/** The marketplace wants the owner to log in or to prove that they are human. */
		LOGIN_REQUIRED,

		FAILED

	}

}
