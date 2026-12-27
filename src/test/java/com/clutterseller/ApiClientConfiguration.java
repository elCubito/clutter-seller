package com.clutterseller;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.MockMvcBuilderCustomizer;
import org.springframework.context.annotation.Bean;

/**
 * Makes MockMvc send what the real clients send with every request: credentials and the CSRF header.
 */
@TestConfiguration(proxyBeanMethods = false)
public class ApiClientConfiguration {

	public static final String USERNAME = "clutter";

	/** Also set in src/test/resources/config/application.yml. */
	public static final String PASSWORD = "test-password";

	@Bean
	MockMvcBuilderCustomizer authenticatedRequests() {
		return builder -> builder.defaultRequest(
				get("/").with(httpBasic(USERNAME, PASSWORD)).header("X-Requested-With", "XMLHttpRequest"));
	}

}
