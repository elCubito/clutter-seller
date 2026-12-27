package com.clutterseller.form;

/**
 * Thrown when filling in a form cannot be started.
 */
class FormFillingException extends RuntimeException {

	enum Reason {

		FORMS_UNSUPPORTED,

		/** There is one browser, so one form at a time. */
		FORMS_BUSY,

		/** The marketplace would not accept the title or the description. */
		TEXT_TOO_SHORT

	}

	private final Reason reason;

	FormFillingException(Reason reason, String message) {
		super(message);
		this.reason = reason;
	}

	Reason reason() {
		return reason;
	}

}
