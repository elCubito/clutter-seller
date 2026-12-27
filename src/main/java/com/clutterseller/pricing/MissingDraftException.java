package com.clutterseller.pricing;

import java.util.UUID;

public class MissingDraftException extends RuntimeException {

	MissingDraftException(UUID itemId) {
		super("Item " + itemId + " has no draft yet");
	}

}
