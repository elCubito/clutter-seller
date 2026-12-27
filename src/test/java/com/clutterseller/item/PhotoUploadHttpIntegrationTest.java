package com.clutterseller.item;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Arrays;
import java.util.Base64;

import com.clutterseller.ApiClientConfiguration;
import com.clutterseller.TestcontainersConfiguration;
import com.clutterseller.photo.TestImages;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;

/**
 * Multipart uploads through a real Tomcat. MockMvc skips the container, and with it the size limits, what happens
 * to the connection when they are exceeded, and the decoding of form fields.
 */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@Import(TestcontainersConfiguration.class)
class PhotoUploadHttpIntegrationTest {

	private static final String BOUNDARY = "test-boundary";

	private static final int MEGABYTE = 1024 * 1024;

	@LocalServerPort
	private int port;

	@Test
	void acceptsPhotoWithPolishNote() throws Exception {
		HttpResponse<String> response = post("Żółta kurtka", TestImages.jpeg(100, 50));

		assertThat(response.statusCode()).isEqualTo(201);
		assertThat(response.body()).contains("Żółta kurtka");
	}

	@Test
	void acceptsSeveralPhotosOfUsualPhoneSize() throws Exception {
		// Over Spring's default limits of 1 MB per file and 10 MB per request; padding after the image is ignored.
		byte[] photo = Arrays.copyOf(TestImages.jpeg(1000, 500), 5 * MEGABYTE);

		HttpResponse<String> response = post("", photo, photo, photo);

		assertThat(response.statusCode()).isEqualTo(201);
	}

	@Test
	void tooLargeFileGetsResponseInsteadOfBrokenConnection() throws Exception {
		// Over the 15 MB limit per file, below the 100 MB limit per request.
		HttpResponse<String> response = post("", new byte[40 * MEGABYTE]);

		assertThat(response.statusCode()).isEqualTo(413);
		assertThat(response.headers().firstValue("Content-Type")).contains("application/problem+json");
	}

	@Test
	void tooLargeRequestGetsResponseInsteadOfBrokenConnection() throws Exception {
		HttpResponse<String> response = post("", new byte[110 * MEGABYTE]);

		assertThat(response.statusCode()).isEqualTo(413);
	}

	private HttpResponse<String> post(String note, byte[]... photos) throws Exception {
		ByteArrayOutputStream body = new ByteArrayOutputStream();
		body.writeBytes(("--" + BOUNDARY + "\r\nContent-Disposition: form-data; name=\"note\"\r\n\r\n" + note)
				.getBytes(StandardCharsets.UTF_8));
		for (byte[] photo : photos) {
			body.writeBytes(("\r\n--" + BOUNDARY + "\r\nContent-Disposition: form-data; name=\"photos\"; "
					+ "filename=\"a.jpg\"\r\nContent-Type: image/jpeg\r\n\r\n").getBytes(StandardCharsets.UTF_8));
			body.writeBytes(photo);
		}
		body.writeBytes(("\r\n--" + BOUNDARY + "--\r\n").getBytes(StandardCharsets.UTF_8));

		HttpRequest request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/items"))
				.header("Authorization", "Basic " + Base64.getEncoder().encodeToString(
						(ApiClientConfiguration.USERNAME + ":" + ApiClientConfiguration.PASSWORD).getBytes()))
				.header("X-Requested-With", "XMLHttpRequest")
				.header("Content-Type", "multipart/form-data; boundary=" + BOUNDARY)
				.timeout(Duration.ofSeconds(30))
				.POST(HttpRequest.BodyPublishers.ofByteArray(body.toByteArray()))
				.build();
		try (HttpClient client = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).build()) {
			return client.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
		}
	}

}
