package com.clutterseller.form;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import com.clutterseller.form.FormFilling.Status;
import com.clutterseller.item.FailureReason;
import com.clutterseller.item.Marketplace;

/**
 * The queue of forms and what is on its way there.
 * @param supported marketplaces whose forms the application can fill in
 * @param pause why the queue is paused; null when it is not
 * @param preparing number of items for which AI still prepares the description or the price
 * @param toDecide items that were to be listed without a review, but need a decision of the owner
 * @param forms in the order in which they are filled in, also the published ones until the owner has seen the remarks
 */
record FormOverview(List<Marketplace> supported, Pause pause, int preparing, List<ItemToDecide> toDecide,
		List<Form> forms) {

	enum Pause {

		OWNER,

		/** The application was started while forms were waiting. The browser should not start working by itself. */
		RESTART,

		/** These would make every next form fail too. */
		RATE_LIMITED, LOGIN_REQUIRED, UNAVAILABLE

	}

	/** @param title null when AI has not prepared a draft */
	record ItemToDecide(UUID itemId, String title, String note, UUID mainPhotoId) {
	}

	/**
	 * @param url link of the listing; null until it is recorded
	 * @param unwanted whether the item may be online although it is not to be offered there any more, e.g. because it was
	 * sold elsewhere
	 */
	record Form(UUID itemId, String title, BigDecimal price, UUID mainPhotoId, Marketplace marketplace, String url,
			boolean unwanted, Status status, FailureReason failureReason, List<String> toCheck) {
	}

}
