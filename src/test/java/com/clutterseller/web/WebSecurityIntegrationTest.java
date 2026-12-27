package com.clutterseller.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;

import com.clutterseller.ApiClientConfiguration;
import com.clutterseller.TestcontainersConfiguration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

/**
 * Requests are built from scratch here, without the defaults of {@link ApiClientConfiguration}.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class WebSecurityIntegrationTest {

	private static final RequestPostProcessor OWNER =
			httpBasic(ApiClientConfiguration.USERNAME, ApiClientConfiguration.PASSWORD);

	@Autowired
	private MockMvcTester mvc;

	@ParameterizedTest
	@ValueSource(strings = { "/", "/index.html", "/items/1", "/api/items", "/api/unknown", "/actuator" })
	void asksForCredentials(String path) {
		assertThat(mvc.get().uri(path)).hasStatus(HttpStatus.UNAUTHORIZED)
				.headers().hasHeaderSatisfying(HttpHeaders.WWW_AUTHENTICATE,
						values -> assertThat(values.getFirst()).startsWith("Basic"));
	}

	@Test
	void rejectsWrongPassword() {
		assertThat(mvc.get().uri("/api/items").with(httpBasic(ApiClientConfiguration.USERNAME, "wrong")))
				.hasStatus(HttpStatus.UNAUTHORIZED);
	}

	@Test
	void healthNeedsNoCredentials() {
		assertThat(mvc.get().uri("/actuator/health")).hasStatusOk();
	}

	@Test
	void createsNoSession() {
		assertThat(mvc.get().uri("/api/items").with(OWNER)).hasStatusOk().doesNotContainHeader(HttpHeaders.SET_COOKIE);
	}

	@Test
	void rejectsFormOfAnotherSiteDespiteRememberedCredentials() {
		assertThat(mvc.post().uri("/api/items").multipart()
				.file(new MockMultipartFile("photos", new byte[] { 1 })).with(OWNER))
				.hasStatus(HttpStatus.FORBIDDEN);
	}

	@Test
	void grantsNoCorsPreflight() {
		assertThat(mvc.options().uri("/api/items").with(OWNER)
				.header(HttpHeaders.ORIGIN, "https://example.com")
				.header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "POST")
				.header(HttpHeaders.ACCESS_CONTROL_REQUEST_HEADERS, RequestedWithFilter.HEADER))
				.doesNotContainHeader(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN);
	}

	@Test
	void unknownApiPathAndMissingFileAreNotFound() {
		assertThat(mvc.get().uri("/api/unknown").with(OWNER)).hasStatus(HttpStatus.NOT_FOUND);
		assertThat(mvc.get().uri("/missing.js").with(OWNER)).hasStatus(HttpStatus.NOT_FOUND);
	}

}
