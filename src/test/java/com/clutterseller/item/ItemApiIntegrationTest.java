package com.clutterseller.item;

import static org.assertj.core.api.Assertions.assertThat;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import javax.imageio.ImageIO;

import com.clutterseller.TestcontainersConfiguration;
import com.clutterseller.photo.PhotoProperties;
import com.clutterseller.photo.TestImages;
import com.drew.imaging.ImageMetadataReader;
import com.drew.metadata.exif.GpsDirectory;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/**
 * The items API end to end: HTTP, Postgres and files on disk.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class ItemApiIntegrationTest {

	@Autowired
	private MockMvcTester mvc;

	@Autowired
	private JdbcClient jdbc;

	@Autowired
	private PhotoProperties photoProperties;

	@Test
	void createsItemWithPhotosInUploadOrder() {
		MvcTestResult result = create("  Kurtka zimowa  ", TestImages.jpeg(100, 50), TestImages.jpeg(110, 50),
				TestImages.jpeg(120, 50));

		assertThat(result).hasStatus(HttpStatus.CREATED);
		String id = read(result, "$.id");
		assertThat(result).hasHeader(HttpHeaders.LOCATION, "http://localhost/api/items/" + id);
		assertThat(result).bodyJson().extractingPath("$.status").isEqualTo("NEW");
		assertThat(result).bodyJson().extractingPath("$.note").isEqualTo("Kurtka zimowa");
		assertThat(result).bodyJson().extractingPath("$.photos[*].position").asArray().containsExactly(0, 1, 2);
		assertThat(result).bodyJson().extractingPath("$.photos[*].width").asArray().containsExactly(100, 110, 120);
		assertThat(result).bodyJson().extractingPath("$.listings[*].marketplace").asArray()
				.containsExactly("OLX", "VINTED");
		assertThat(result).bodyJson().extractingPath("$.listings[*].selected").asArray()
				.containsExactly(false, false);
	}

	@Test
	void detailsMatchCreationResponse() throws Exception {
		MvcTestResult created = create("Lampa", TestImages.jpeg(100, 50));

		assertThat(mvc.get().uri("/api/items/{id}", (String) read(created, "$.id")))
				.hasStatusOk()
				.bodyJson()
				.isStrictlyEqualTo(created.getResponse().getContentAsString(StandardCharsets.UTF_8));
	}

	@Test
	void storedPhotoIsUprightAndHasNoGps() throws Exception {
		MvcTestResult created = create(null, TestImages.jpegWithExif(1000, 500, 6));
		String photoUri = "/api/items/" + read(created, "$.id") + "/photos/" + read(created, "$.photos[0].id");

		Map<String, Integer> expectedWidths = Map.of(photoUri, 500, photoUri + "/thumbnail", 200);
		for (String uri : expectedWidths.keySet()) {
			MvcTestResult file = mvc.get().uri(uri).exchange();

			assertThat(file).hasStatusOk().hasContentType(MediaType.IMAGE_JPEG);
			assertThat(file.getResponse().getHeader(HttpHeaders.CACHE_CONTROL)).contains("private", "immutable");
			byte[] content = file.getResponse().getContentAsByteArray();
			assertThat(ImageMetadataReader.readMetadata(new ByteArrayInputStream(content))
					.getFirstDirectoryOfType(GpsDirectory.class)).isNull();
			BufferedImage image = ImageIO.read(new ByteArrayInputStream(content));
			assertThat(image.getWidth()).isEqualTo(expectedWidths.get(uri));
			assertThat(image.getHeight()).isEqualTo(2 * expectedWidths.get(uri));
		}
	}

	@Test
	void rejectsRequestWithoutPhotos() {
		assertThat(mvc.post().uri("/api/items").multipart().param("note", "bez zdjęć")).hasStatus(HttpStatus.BAD_REQUEST);
	}

	@Test
	void rejectsTooLongNote() {
		assertThat(create("x".repeat(Item.NOTE_MAX_LENGTH + 1), TestImages.jpeg(10, 10)))
				.hasStatus(HttpStatus.BAD_REQUEST);
	}

	@Test
	void rejectsWholeRequestWhenOneFileIsNotPhoto() {
		long before = countItems();

		MvcTestResult result = create(null, TestImages.jpeg(10, 10), "GIF89a?".getBytes(StandardCharsets.UTF_8));

		assertThat(result).hasStatus(HttpStatus.UNSUPPORTED_MEDIA_TYPE)
				.hasContentType(MediaType.APPLICATION_PROBLEM_JSON);
		assertThat(result).bodyJson().extractingPath("$.reason").isEqualTo("UNSUPPORTED_FORMAT");
		assertThat(result).bodyJson().extractingPath("$.photoIndex").isEqualTo(1);
		assertThat(countItems()).isEqualTo(before);
	}

	@Test
	void listsNewestFirstWithMainPhoto() {
		MvcTestResult older = create("starszy", TestImages.jpeg(10, 10));
		MvcTestResult newer = create("nowszy", TestImages.jpeg(10, 10), TestImages.jpeg(10, 10));

		MvcTestResult list = mvc.get().uri("/api/items").exchange();

		// Other tests share the database, but nothing newer can appear in between: tests run one at a time.
		assertThat(list).hasStatusOk();
		assertThat(list).bodyJson().extractingPath("$[0].id").isEqualTo(read(newer, "$.id"));
		assertThat(list).bodyJson().extractingPath("$[0].photoCount").isEqualTo(2);
		assertThat(list).bodyJson().extractingPath("$[0].mainPhotoId").isEqualTo(read(newer, "$.photos[0].id"));
		assertThat(list).bodyJson().extractingPath("$[1].id").isEqualTo(read(older, "$.id"));
	}

	@Test
	void reordersPhotos() {
		MvcTestResult created = create(null, TestImages.jpeg(10, 10), TestImages.jpeg(11, 10), TestImages.jpeg(12, 10));
		String id = read(created, "$.id");
		List<String> photoIds = read(created, "$.photos[*].id");
		List<String> newOrder = List.of(photoIds.get(1), photoIds.get(2), photoIds.get(0));

		assertThat(reorder(id, newOrder)).hasStatus(HttpStatus.NO_CONTENT);

		assertThat(mvc.get().uri("/api/items/{id}", id)).bodyJson().extractingPath("$.photos[*].id").asArray()
				.containsExactlyElementsOf(newOrder);
		assertThat(mvc.get().uri("/api/items")).bodyJson()
				.extractingPath("$[?(@.id == '" + id + "')].mainPhotoId").asArray().containsExactly(newOrder.getFirst());
	}

	@Test
	void rejectsOrderThatIsNotPermutationOfPhotos() {
		MvcTestResult created = create(null, TestImages.jpeg(10, 10), TestImages.jpeg(11, 10));
		String id = read(created, "$.id");
		List<String> photoIds = read(created, "$.photos[*].id");
		String first = photoIds.get(0);

		List<String> withStranger = new ArrayList<>(photoIds);
		withStranger.add(UUID.randomUUID().toString());
		for (List<String> order : List.of(List.of(first), List.of(first, first), withStranger, List.<String>of())) {
			assertThat(reorder(id, order)).as("order %s", order).hasStatus(HttpStatus.BAD_REQUEST);
		}
		assertThat(mvc.put().uri("/api/items/{id}/photos/order", id).contentType(MediaType.APPLICATION_JSON)
				.content("{}")).hasStatus(HttpStatus.BAD_REQUEST);
	}

	@Test
	void deletesItemWithRowsAndFiles() {
		MvcTestResult created = create(null, TestImages.jpeg(10, 10));
		String id = read(created, "$.id");
		Path directory = photoProperties.storageDir().resolve(id);
		assertThat(directory).isDirectory();

		assertThat(mvc.delete().uri("/api/items/{id}", id)).hasStatus(HttpStatus.NO_CONTENT);

		assertThat(directory).doesNotExist();
		assertThat(jdbc.sql("SELECT count(*) FROM photo WHERE item_id = ?::uuid").param(id).query(Long.class).single())
				.isZero();
		assertThat(mvc.get().uri("/api/items/{id}", id)).hasStatus(HttpStatus.NOT_FOUND);
	}

	@Test
	void unknownItemOrPhotoIsNotFound() {
		UUID unknown = UUID.randomUUID();

		assertThat(mvc.get().uri("/api/items/{id}", unknown)).hasStatus(HttpStatus.NOT_FOUND)
				.hasContentType(MediaType.APPLICATION_PROBLEM_JSON);
		assertThat(mvc.delete().uri("/api/items/{id}", unknown)).hasStatus(HttpStatus.NOT_FOUND);
		assertThat(reorder(unknown.toString(), List.of())).hasStatus(HttpStatus.NOT_FOUND);
		assertThat(mvc.get().uri("/api/items/{id}/photos/{photo}", unknown, unknown)).hasStatus(HttpStatus.NOT_FOUND);
	}

	@Test
	void malformedIdIsBadRequest() {
		assertThat(mvc.get().uri("/api/items/not-a-uuid")).hasStatus(HttpStatus.BAD_REQUEST);
	}

	private MvcTestResult create(String note, byte[]... photos) {
		var request = mvc.post().uri("/api/items").multipart();
		for (byte[] photo : photos) {
			// Same name and type for every file: the server must look at the content only.
			request.file(new MockMultipartFile("photos", "photo.jpg", "image/jpeg", photo));
		}
		if (note != null) {
			request.param("note", note);
		}
		return request.exchange();
	}

	private MvcTestResult reorder(String itemId, List<String> photoIds) {
		String ids = photoIds.isEmpty() ? "" : '"' + String.join("\",\"", photoIds) + '"';
		return mvc.put().uri("/api/items/{id}/photos/order", itemId)
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"photoIds\":[" + ids + "]}")
				.exchange();
	}

	private long countItems() {
		return jdbc.sql("SELECT count(*) FROM item").query(Long.class).single();
	}

	private static <T> T read(MvcTestResult result, String path) {
		return JsonPath.read(new String(result.getResponse().getContentAsByteArray(), StandardCharsets.UTF_8), path);
	}

}
