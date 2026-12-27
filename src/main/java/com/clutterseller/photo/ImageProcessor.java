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
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.locks.Lock;
import java.util.concurrent.locks.ReentrantLock;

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
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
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

	private static final Logger log = LoggerFactory.getLogger(ImageProcessor.class);

	private final PhotoProperties properties;

	// A decoded 50-megapixel photo takes about 150 MB, so only one may be processed at a time in the whole app.
	private final Lock lock = new ReentrantLock(true);

	ImageProcessor(PhotoProperties properties) {
		this.properties = properties;
	}

	/**
	 * Decodes, scales down, rotates upright and re-encodes a photo.
	 * @throws InvalidPhotoException when the content is not an acceptable photo
	 */
	ProcessedPhoto process(byte[] upload) {
		lock.lock();
		try {
			BufferedImage scaled = scaleDown(decode(upload), properties.maxDimension());
			BufferedImage full = applyOrientation(scaled, readOrientation(upload));
			BufferedImage thumbnail = scaleDown(full, properties.thumbnailDimension());
			return new ProcessedPhoto(encode(full), encode(thumbnail), full.getWidth(), full.getHeight());
		}
		finally {
			lock.unlock();
		}
	}

	/**
	 * Scales down a photo that has already been processed.
	 */
	byte[] scale(byte[] image, int maxDimension) {
		lock.lock();
		try {
			return encode(scaleDown(decode(image), maxDimension));
		}
		finally {
			lock.unlock();
		}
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
				List<String> warnings = new ArrayList<>();
				reader.addIIOReadWarningListener((source, warning) -> warnings.add(warning));
				BufferedImage image = reader.read(0);
				if (!warnings.isEmpty()) {
					// The JPEG reader does not fail on a file that was cut off, it fills the rest with gray.
					if (isTruncatedJpeg(upload)) {
						throw new InvalidPhotoException(Reason.UNREADABLE, "Photo file is incomplete");
					}
					log.warn("Photo decoded with warnings: {}", warnings);
				}
				return image;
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

	/**
	 * Whether the end-of-image marker is missing after the last start-of-scan marker. Neither can occur inside the
	 * compressed data, and looking only behind the last scan skips the complete thumbnail embedded in EXIF.
	 */
	private static boolean isTruncatedJpeg(byte[] file) {
		if (file[0] != (byte) 0xFF || file[1] != (byte) 0xD8) {
			return false;
		}
		for (int i = file.length - 2; i >= 0; i--) {
			if (file[i] == (byte) 0xFF) {
				if (file[i + 1] == (byte) 0xD9) {
					return false;
				}
				if (file[i + 1] == (byte) 0xDA) {
					return true;
				}
			}
		}
		return true;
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
			log.info("Photo has unreadable metadata, assuming it is upright", e);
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
