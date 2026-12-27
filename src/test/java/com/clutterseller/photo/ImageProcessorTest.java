package com.clutterseller.photo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.color.ColorSpace;
import java.awt.color.ICC_Profile;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Map;
import java.util.zip.CRC32;

import javax.imageio.ImageIO;

import com.clutterseller.photo.InvalidPhotoException.Reason;
import com.drew.imaging.ImageMetadataReader;
import com.drew.metadata.exif.ExifDirectoryBase;
import com.drew.metadata.exif.GpsDirectory;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.MapConfigurationPropertySource;

class ImageProcessorTest {

	private static final long MAX_PIXELS = 1_000_000;

	private final ImageProcessor processor =
			new ImageProcessor(new PhotoProperties(Path.of("unused"), 800, 100, 0.85f, MAX_PIXELS));

	@Test
	void removesExifAndGps() throws Exception {
		byte[] upload = TestImages.jpegWithExif(400, 200, 1);
		assertThat(gps(upload).getGeoLocation()).as("the generated upload has a GPS position").isNotNull();

		ProcessedPhoto photo = processor.process(upload);

		for (byte[] file : new byte[][] { photo.image(), photo.thumbnail() }) {
			assertThat(gps(file)).isNull();
			assertThat(ImageMetadataReader.readMetadata(new ByteArrayInputStream(file))
					.getDirectoriesOfType(ExifDirectoryBase.class)).isEmpty();
		}
	}

	// Expected corners after viewing the photo upright: R, G, B, Y as in TestImages.quarters.
	@ParameterizedTest(name = "orientation {0}")
	@CsvSource({
			"1, RED,    GREEN,  BLUE,   YELLOW",
			"2, GREEN,  RED,    YELLOW, BLUE",
			"3, YELLOW, BLUE,   GREEN,  RED",
			"4, BLUE,   YELLOW, RED,    GREEN",
			"5, RED,    BLUE,   GREEN,  YELLOW",
			"6, BLUE,   RED,    YELLOW, GREEN",
			"7, YELLOW, GREEN,  BLUE,   RED",
			"8, GREEN,  YELLOW, RED,    BLUE" })
	void turnsPhotoUpright(int orientation, String topLeft, String topRight, String bottomLeft, String bottomRight)
			throws IOException {
		ProcessedPhoto photo = processor.process(TestImages.jpegWithExif(400, 200, orientation));

		boolean sidesSwapped = orientation >= 5;
		assertThat(photo.width()).isEqualTo(sidesSwapped ? 200 : 400);
		assertThat(photo.height()).isEqualTo(sidesSwapped ? 400 : 200);
		for (byte[] file : new byte[][] { photo.image(), photo.thumbnail() }) {
			BufferedImage image = decode(file);
			int right = image.getWidth() - 10;
			int bottom = image.getHeight() - 10;
			assertColor(image, 10, 10, topLeft);
			assertColor(image, right, 10, topRight);
			assertColor(image, 10, bottom, bottomLeft);
			assertColor(image, right, bottom, bottomRight);
		}
	}

	@ParameterizedTest
	@CsvSource({
			"1000, 500, 800, 400, 100,  50",
			" 500,1000, 400, 800,  50, 100",
			" 300, 200, 300, 200, 100,  67",
			"  40,  30,  40,  30,  40,  30",
			" 900,   1, 800,   1, 100,   1" })
	void limitsLongerSideAndNeverEnlarges(int width, int height, int fullWidth, int fullHeight, int thumbWidth,
			int thumbHeight) throws IOException {
		ProcessedPhoto photo = processor.process(TestImages.jpeg(width, height));

		BufferedImage full = decode(photo.image());
		BufferedImage thumbnail = decode(photo.thumbnail());
		assertThat(new int[] { full.getWidth(), full.getHeight() }).containsExactly(fullWidth, fullHeight);
		assertThat(new int[] { photo.width(), photo.height() }).containsExactly(fullWidth, fullHeight);
		assertThat(new int[] { thumbnail.getWidth(), thumbnail.getHeight() }).containsExactly(thumbWidth, thumbHeight);
	}

	@Test
	void convertsPngToJpegWithWhiteInsteadOfTransparency() throws IOException {
		byte[] png = TestImages.encode(new BufferedImage(50, 50, BufferedImage.TYPE_INT_ARGB), "png");

		ProcessedPhoto photo = processor.process(png);

		assertThat(photo.image()).startsWith(0xFF, 0xD8, 0xFF);
		assertColor(decode(photo.image()), 25, 25, "WHITE");
	}

	@Test
	void convertsEmbeddedColorProfileToSrgb() throws IOException {
		// Phones embed wide-gamut profiles. The profile is dropped with the metadata, so the colors must be
		// converted. Linear RGB stands in for them here, as the JDK ships with that profile.
		BufferedImage gray = new BufferedImage(50, 50, BufferedImage.TYPE_INT_RGB);
		Graphics2D graphics = gray.createGraphics();
		graphics.setColor(new Color(55, 55, 55));
		graphics.fillRect(0, 0, 50, 50);
		graphics.dispose();
		byte[] upload = TestImages.withColorProfile(TestImages.encode(gray, "jpeg"),
				ICC_Profile.getInstance(ColorSpace.CS_LINEAR_RGB));

		int converted = new Color(decode(processor.process(upload).image()).getRGB(25, 25)).getGreen();

		// 55/255 in linear light is about 128/255 in sRGB.
		assertThat(converted).isCloseTo(128, within(5));
	}

	@ParameterizedTest
	@ValueSource(strings = { "gif", "bmp" })
	void rejectsOtherImageFormats(String format) {
		assertRejected(TestImages.encode(TestImages.quarters(20, 20), format), Reason.UNSUPPORTED_FORMAT);
	}

	@Test
	void rejectsContentThatIsNotAnImage() {
		assertRejected("not an image".getBytes(StandardCharsets.UTF_8), Reason.UNSUPPORTED_FORMAT);
		assertRejected(new byte[0], Reason.UNSUPPORTED_FORMAT);
	}

	@Test
	void rejectsCorruptImage() {
		byte[] headerOnly = Arrays.copyOf(TestImages.encode(TestImages.quarters(20, 20), "png"), 40);

		assertRejected(headerOnly, Reason.UNREADABLE);
	}

	@ParameterizedTest
	@ValueSource(doubles = { 0.1, 0.5, 0.95 })
	void rejectsJpegThatWasCutOff(double part) {
		// With an embedded complete thumbnail, like in phone photos, whose end marker must not be mistaken.
		byte[] photo = TestImages.insertSegment(TestImages.jpeg(900, 900), TestImages.thumbnailSegment());
		assertThat(processor.process(photo).width()).isEqualTo(800);

		assertRejected(Arrays.copyOf(photo, (int) (photo.length * part)), Reason.UNREADABLE);
	}

	@Test
	void acceptsJpegWithTrailingData() {
		// Some phones append a video ("motion photo") after the image.
		byte[] photo = TestImages.jpeg(100, 50);

		assertThat(processor.process(Arrays.copyOf(photo, photo.length + 5000)).width()).isEqualTo(100);
	}

	@Test
	void defaultPixelLimitFits50MegapixelPhones() {
		var defaults = new Binder(new MapConfigurationPropertySource(Map.of("clutter.photos.storage-dir", "unused")))
				.bind("clutter.photos", PhotoProperties.class).get();

		assertThat(defaults.maxPixels()).isGreaterThanOrEqualTo(8192 * 6144);
	}

	@Test
	void acceptsPhotoExactlyAtPixelLimit() {
		assertThat(processor.process(TestImages.jpeg(1000, 1000)).width()).isEqualTo(800);
	}

	@Test
	void rejectsDecompressionBombByItsHeader() {
		// Declares 50000 x 50000 pixels (7.5 GB decoded) but holds no pixel data. The reason shows that only the
		// header was read: decoding would have failed as UNREADABLE.
		assertRejected(pngHeader(50_000, 50_000), Reason.TOO_MANY_PIXELS);
	}

	private void assertRejected(byte[] upload, Reason reason) {
		assertThatThrownBy(() -> processor.process(upload))
				.isInstanceOfSatisfying(InvalidPhotoException.class, e -> assertThat(e.reason()).isEqualTo(reason));
	}

	private static byte[] pngHeader(int width, int height) {
		byte[] ihdr = ByteBuffer.allocate(17)
				.put("IHDR".getBytes(StandardCharsets.US_ASCII))
				.putInt(width)
				.putInt(height)
				.put(new byte[] { 8, 2, 0, 0, 0 }) // 8-bit RGB, no interlacing
				.array();
		CRC32 crc = new CRC32();
		crc.update(ihdr);
		return ByteBuffer.allocate(33)
				.putLong(0x89504E470D0A1A0AL)
				.putInt(13)
				.put(ihdr)
				.putInt((int) crc.getValue())
				.array();
	}

	private static GpsDirectory gps(byte[] image) throws Exception {
		return ImageMetadataReader.readMetadata(new ByteArrayInputStream(image))
				.getFirstDirectoryOfType(GpsDirectory.class);
	}

	private static BufferedImage decode(byte[] image) throws IOException {
		return ImageIO.read(new ByteArrayInputStream(image));
	}

	private static void assertColor(BufferedImage image, int x, int y, String name) {
		Color expected = switch (name) {
			case "RED" -> Color.RED;
			case "GREEN" -> Color.GREEN;
			case "BLUE" -> Color.BLUE;
			case "YELLOW" -> Color.YELLOW;
			case "WHITE" -> Color.WHITE;
			default -> throw new IllegalArgumentException(name);
		};
		// JPEG is lossy, so compare with a tolerance.
		Color actual = new Color(image.getRGB(x, y));
		assertThat(actual.getRed()).as("red at %d,%d", x, y).isCloseTo(expected.getRed(), within(30));
		assertThat(actual.getGreen()).as("green at %d,%d", x, y).isCloseTo(expected.getGreen(), within(30));
		assertThat(actual.getBlue()).as("blue at %d,%d", x, y).isCloseTo(expected.getBlue(), within(30));
	}

}
