package com.clutterseller.form;

import java.net.URI;
import java.util.Map;

import com.clutterseller.item.Marketplace;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Settings of filling in forms.
 * @param enabled only makes sense where the application runs on the computer with Chrome
 * @param addresses page with the form of every marketplace for which this works
 */
@ConfigurationProperties("clutter.forms")
record FormProperties(boolean enabled, Map<Marketplace, URI> addresses) {

	FormProperties {
		addresses = addresses == null ? Map.of() : Map.copyOf(addresses);
	}

	boolean supports(Marketplace marketplace) {
		return enabled && addresses.containsKey(marketplace);
	}

}
