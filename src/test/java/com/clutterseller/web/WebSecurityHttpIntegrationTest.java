package com.clutterseller.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.util.Base64;

import com.clutterseller.ApiClientConfiguration;
import com.clutterseller.TestcontainersConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;

/**
 * Over real HTTP, because MockMvc does not perform the error dispatch that decides about the final status here.
 */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@Import(TestcontainersConfiguration.class)
class WebSecurityHttpIntegrationTest {

	@LocalServerPort
	private int port;

	@Test
	void missingHeaderIsForbiddenRatherThanUnauthorized() throws Exception {
		HttpResponse<String> response = send(HttpRequest.newBuilder(uri())
				.POST(BodyPublishers.noBody())
				.header("Authorization", "Basic " + Base64.getEncoder().encodeToString(
						(ApiClientConfiguration.USERNAME + ":" + ApiClientConfiguration.PASSWORD).getBytes())));

		assertThat(response.statusCode()).isEqualTo(403);
		assertThat(response.headers().firstValue("WWW-Authenticate")).isEmpty();
	}

	@Test
	void requestOfOurFrontendWithoutCredentialsMakesTheBrowserAskForThem() throws Exception {
		HttpResponse<String> response = send(
				HttpRequest.newBuilder(uri()).header(RequestedWithFilter.HEADER, "clutter-seller"));

		assertThat(response.statusCode()).isEqualTo(401);
		assertThat(response.headers().firstValue("WWW-Authenticate").orElseThrow()).startsWith("Basic");
	}

	private URI uri() {
		return URI.create("http://localhost:" + port + "/api/items");
	}

	private static HttpResponse<String> send(HttpRequest.Builder request) throws Exception {
		try (HttpClient client = HttpClient.newHttpClient()) {
			return client.send(request.build(), BodyHandlers.ofString());
		}
	}

}
