package com.clutterseller.photo;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.color.ICC_Profile;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;

import javax.imageio.ImageIO;

/**
 * Generates images for tests, so that no real photos (with real locations) end up in the repository.
 */
public final class TestImages {

	private TestImages() {
	}

	/** An image whose quarters are red, green (top), blue, yellow (bottom), to make rotation visible. */
	public static BufferedImage quarters(int width, int height) {
		BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
		Graphics2D graphics = image.createGraphics();
		int x = width / 2;
		int y = height / 2;
		graphics.setColor(Color.RED);
		graphics.fillRect(0, 0, x, y);
		graphics.setColor(Color.GREEN);
		graphics.fillRect(x, 0, width - x, y);
		graphics.setColor(Color.BLUE);
		graphics.fillRect(0, y, x, height - y);
		graphics.setColor(Color.YELLOW);
		graphics.fillRect(x, y, width - x, height - y);
		graphics.dispose();
		return image;
	}

	public static byte[] jpeg(int width, int height) {
		return encode(quarters(width, height), "jpeg");
	}

	/** Like a phone photo: a JPEG with an EXIF segment holding the orientation and a GPS position of 0,0. */
	public static byte[] jpegWithExif(int width, int height, int orientation) {
		return insertSegment(jpeg(width, height), exifSegment(orientation));
	}

	/** Embeds an ICC profile without converting the pixels, i.e. changes what their values mean. */
	public static byte[] withColorProfile(byte[] jpeg, ICC_Profile profile) {
		byte[] data = profile.getData();
		byte[] header = "ICC_PROFILE\0".getBytes(StandardCharsets.US_ASCII);
		int length = 2 + header.length + 2 + data.length;
		return insertSegment(jpeg, ByteBuffer.allocate(2 + length)
				.putShort((short) 0xFFE2)
				.putShort((short) length)
				.put(header)
				.put(new byte[] { 1, 1 }) // chunk 1 of 1
				.put(data)
				.array());
	}

	/** An application segment that holds a complete small JPEG. */
	static byte[] thumbnailSegment() {
		byte[] thumbnail = jpeg(16, 16);
		return ByteBuffer.allocate(4 + thumbnail.length)
				.putShort((short) 0xFFE5)
				.putShort((short) (2 + thumbnail.length))
				.put(thumbnail)
				.array();
	}

	static byte[] insertSegment(byte[] jpeg, byte[] segment) {
		// Right after the two-byte start-of-image marker.
		return ByteBuffer.allocate(jpeg.length + segment.length)
				.put(jpeg, 0, 2)
				.put(segment)
				.put(jpeg, 2, jpeg.length - 2)
				.array();
	}

	public static byte[] encode(BufferedImage image, String format) {
		ByteArrayOutputStream bytes = new ByteArrayOutputStream();
		try {
			if (!ImageIO.write(image, format, bytes)) {
				throw new IllegalArgumentException("No writer for " + format);
			}
		}
		catch (IOException e) {
			throw new UncheckedIOException(e);
		}
		return bytes.toByteArray();
	}

	private static byte[] exifSegment(int orientation) {
		int ifd0 = 8;
		int gpsIfd = ifd0 + 2 + 2 * 12 + 4;
		int coordinates = gpsIfd + 2 + 4 * 12 + 4;
		ByteBuffer tiff = ByteBuffer.allocate(coordinates + 24); // big-endian by default, hence "MM"
		tiff.put("MM".getBytes(StandardCharsets.US_ASCII)).putShort((short) 42).putInt(ifd0);

		tiff.putShort((short) 2);
		entry(tiff, 0x0112, 3, 1).putShort((short) orientation).putShort((short) 0);
		entry(tiff, 0x8825, 4, 1).putInt(gpsIfd);
		tiff.putInt(0);

		tiff.putShort((short) 4);
		entry(tiff, 1, 2, 2).put(new byte[] { 'N', 0, 0, 0 });
		entry(tiff, 2, 5, 3).putInt(coordinates);
		entry(tiff, 3, 2, 2).put(new byte[] { 'E', 0, 0, 0 });
		entry(tiff, 4, 5, 3).putInt(coordinates);
		tiff.putInt(0);

		for (int i = 0; i < 3; i++) {
			tiff.putInt(0).putInt(1); // 0/1 degrees, minutes, seconds
		}

		byte[] header = "Exif\0\0".getBytes(StandardCharsets.US_ASCII);
		int length = 2 + header.length + tiff.capacity();
		return ByteBuffer.allocate(2 + length)
				.putShort((short) 0xFFE1)
				.putShort((short) length)
				.put(header)
				.put(tiff.array())
				.array();
	}

	private static ByteBuffer entry(ByteBuffer tiff, int tag, int type, int count) {
		return tiff.putShort((short) tag).putShort((short) type).putInt(count);
	}

}
