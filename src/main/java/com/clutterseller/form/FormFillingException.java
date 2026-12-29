package com.clutterseller.form;

/**
 * Thrown when filling in a form cannot be started.
 */
class FormFillingException extends RuntimeException {

	enum Reason {

		FORMS_UNSUPPORTED,

		/** The item is not approved, or not for this marketplace, or already listed there. */
		NOT_PENDING,

		/** An earlier attempt may have published the item, and the owner has not confirmed another one. */
		MAYBE_PUBLISHED,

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
