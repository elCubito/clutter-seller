package com.clutterseller.photo;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Iterator;
import java.util.Locale;
import java.util.Set;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageInputStream;
import javax.imageio.stream.MemoryCacheImageInputStream;
import javax.imageio.stream.MemoryCacheImageOutputStream;

import com.clutterseller.photo.InvalidPhotoException.Reason;
import com.drew.imaging.ImageMetadataReader;
import com.drew.imaging.ImageProcessingException;
import com.drew.metadata.exif.ExifIFD0Directory;
import org.springframework.stereotype.Component;

/**
 * Turns an uploaded photo into sanitized JPEGs: a full-size version and a thumbnail.
 *
 * <p>Metadata (EXIF, GPS) is not filtered out but never copied: only pixels are re-encoded into a new file. The one
 * EXIF value that matters, the orientation, is applied to the pixels first.
 */
@Component
class ImageProcessor {

	private static final Set<String> SUPPORTED_FORMATS = Set.of("jpeg", "png");

	private static final int ORIENTATION_NORMAL = 1;

	private final PhotoProperties properties;

	ImageProcessor(PhotoProperties properties) {
		this.properties = properties;
	}

	/**
	 * Decodes, scales down, rotates upright and re-encodes a photo.
	 * @throws InvalidPhotoException when the content is not an acceptable photo
	 */
	ProcessedPhoto process(byte[] upload) {
		BufferedImage scaled = scaleDown(decode(upload), properties.maxDimension());
		BufferedImage full = applyOrientation(scaled, readOrientation(upload));
		BufferedImage thumbnail = scaleDown(full, properties.thumbnailDimension());
		return new ProcessedPhoto(encode(full), encode(thumbnail), full.getWidth(), full.getHeight());
	}

	private BufferedImage decode(byte[] upload) {
		try (ImageInputStream input = new MemoryCacheImageInputStream(new ByteArrayInputStream(upload))) {
			ImageReader reader = findReader(input);
			try {
				reader.setInput(input, true, true);
				// Reads only the header. A tiny file can declare huge dimensions ("decompression bomb"), so the
				// limit has to be checked before the pixels are decoded into memory.
				long pixels = (long) reader.getWidth(0) * reader.getHeight(0);
				if (pixels > properties.maxPixels()) {
					throw new InvalidPhotoException(Reason.TOO_MANY_PIXELS,
							"Photo has " + pixels + " pixels, the limit is " + properties.maxPixels());
				}
				return reader.read(0);
			}
			finally {
				reader.dispose();
			}
		}
		catch (InvalidPhotoException e) {
			throw e;
		}
		catch (IOException | RuntimeException e) {
			// ImageIO readers report some corrupt files with unchecked exceptions.
			throw new InvalidPhotoException(Reason.UNREADABLE, "Photo cannot be decoded", e);
		}
	}

	/** Recognizes the format by content; the client's file name and Content-Type are not trusted. */
	private static ImageReader findReader(ImageInputStream input) throws IOException {
		Iterator<ImageReader> readers = ImageIO.getImageReaders(input);
		while (readers.hasNext()) {
			ImageReader reader = readers.next();
			if (SUPPORTED_FORMATS.contains(reader.getFormatName().toLowerCase(Locale.ROOT))) {
				return reader;
			}
			reader.dispose();
		}
		throw new InvalidPhotoException(Reason.UNSUPPORTED_FORMAT, "Only JPEG and PNG photos are supported");
	}

	private static int readOrientation(byte[] upload) {
		try {
			var directory = ImageMetadataReader.readMetadata(new ByteArrayInputStream(upload))
					.getFirstDirectoryOfType(ExifIFD0Directory.class);
			Integer orientation = directory == null ? null
					: directory.getInteger(ExifIFD0Directory.TAG_ORIENTATION);
			return orientation == null ? ORIENTATION_NORMAL : orientation;
		}
		catch (ImageProcessingException | IOException e) {
			// The pixels were decoded fine; broken metadata is no reason to reject the photo.
			return ORIENTATION_NORMAL;
		}
	}

	/**
	 * Returns an opaque sRGB copy whose longer side is at most {@code maxDimension}; never enlarges.
	 */
	private static BufferedImage scaleDown(BufferedImage source, int maxDimension) {
		double ratio = Math.min(1.0, (double) maxDimension / Math.max(source.getWidth(), source.getHeight()));
		int targetWidth = Math.max(1, (int) Math.round(source.getWidth() * ratio));
		int targetHeight = Math.max(1, (int) Math.round(source.getHeight() * ratio));

		// Bilinear interpolation looks at 2x2 source pixels only, so shrinking more than twice in one go skips
		// pixels and causes jagged edges. Halving repeatedly takes every pixel into account.
		BufferedImage current = source;
		while (current.getWidth() / 2 >= targetWidth && current.getHeight() / 2 >= targetHeight
				&& current.getWidth() / 2 > 0 && current.getHeight() / 2 > 0) {
			current = draw(current, current.getWidth() / 2, current.getHeight() / 2);
		}
		if (current == source || current.getWidth() != targetWidth || current.getHeight() != targetHeight) {
			current = draw(current, targetWidth, targetHeight);
		}
		return current;
	}

	private static BufferedImage draw(BufferedImage source, int width, int height) {
		BufferedImage target = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
		Graphics2D graphics = target.createGraphics();
		try {
			graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION,
					RenderingHints.VALUE_INTERPOLATION_BILINEAR);
			// JPEG has no transparency; without a background, transparent PNG areas would turn black.
			graphics.drawImage(source, 0, 0, width, height, Color.WHITE, null);
		}
		finally {
			graphics.dispose();
		}
		return target;
	}

	/**
	 * Phones store photos as the sensor sees them and only record in EXIF how to turn them. That tag is lost with
	 * the rest of the metadata, so the pixels themselves have to be turned.
	 */
	private static BufferedImage applyOrientation(BufferedImage source, int orientation) {
		int w = source.getWidth();
		int h = source.getHeight();
		// Matrix order: m00, m10, m01, m11, m02, m12, i.e. x' = m00*x + m01*y + m02, y' = m10*x + m11*y + m12.
		AffineTransform transform = switch (orientation) {
			case 2 -> new AffineTransform(-1, 0, 0, 1, w, 0); // mirrored horizontally
			case 3 -> new AffineTransform(-1, 0, 0, -1, w, h); // rotated 180
			case 4 -> new AffineTransform(1, 0, 0, -1, 0, h); // mirrored vertically
			case 5 -> new AffineTransform(0, 1, 1, 0, 0, 0); // transposed
			case 6 -> new AffineTransform(0, 1, -1, 0, h, 0); // needs 90 clockwise
			case 7 -> new AffineTransform(0, -1, -1, 0, h, w); // transposed along the other diagonal
			case 8 -> new AffineTransform(0, -1, 1, 0, 0, w); // needs 90 counterclockwise
			default -> null;
		};
		if (transform == null) {
			return source;
		}
		boolean swapsSides = orientation >= 5;
		BufferedImage target = new BufferedImage(swapsSides ? h : w, swapsSides ? w : h, BufferedImage.TYPE_INT_RGB);
		Graphics2D graphics = target.createGraphics();
		try {
			graphics.drawImage(source, transform, null);
		}
		finally {
			graphics.dispose();
		}
		return target;
	}

	private byte[] encode(BufferedImage image) {
		ByteArrayOutputStream bytes = new ByteArrayOutputStream();
		ImageWriter writer = ImageIO.getImageWritersByFormatName("jpeg").next();
		try (var output = new MemoryCacheImageOutputStream(bytes)) {
			ImageWriteParam param = writer.getDefaultWriteParam();
			param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
			param.setCompressionQuality(properties.jpegQuality());
			writer.setOutput(output);
			writer.write(null, new IIOImage(image, null, null), param);
		}
		catch (IOException e) {
			throw new UncheckedIOException("Cannot encode JPEG in memory", e);
		}
		finally {
			writer.dispose();
		}
		return bytes.toByteArray();
	}

}
