package com.clutterseller.web;

import jakarta.validation.constraints.NotBlank;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * Credentials of the only user. The application does not start without a password.
 */
@Validated
@ConfigurationProperties("clutter.security")
record SecurityProperties(
		@NotBlank @DefaultValue("clutter") String username,
		@NotBlank(message = "must be set, e.g. with CLUTTER_PASSWORD in .env") String password) {

	@Override
	public String toString() {
		return "SecurityProperties[username=" + username + ", password=***]";
	}

}
