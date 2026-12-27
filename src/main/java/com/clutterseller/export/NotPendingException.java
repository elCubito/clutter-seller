package com.clutterseller.export;

import java.util.UUID;

import com.clutterseller.item.Marketplace;

class NotPendingException extends RuntimeException {

	NotPendingException(UUID itemId, Marketplace marketplace) {
		super("Item " + itemId + " is not waiting to be listed on " + marketplace);
	}

}
