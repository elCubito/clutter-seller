package com.clutterseller.photo;

import java.nio.file.Path;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * Photo processing and storage settings.
 *
 * @param storageDir root directory for photo files
 * @param maxDimension longer side of a stored photo, in pixels; smaller photos are not enlarged
 * @param thumbnailDimension longer side of a thumbnail, in pixels
 * @param jpegQuality JPEG quality of stored files, 0 to 1
 * @param maxPixels uploads with more pixels are rejected before they are decoded into memory; the default fits
 * "50 megapixel" phone photos, e.g. 8192 x 6144 = 50.3 million pixels
 */
@Validated
@ConfigurationProperties("clutter.photos")
public record PhotoProperties(
		@NotNull Path storageDir,
		@Positive @DefaultValue("2560") int maxDimension,
		@Positive @DefaultValue("400") int thumbnailDimension,
		@DecimalMin("0.0") @DecimalMax("1.0") @DefaultValue("0.85") float jpegQuality,
		@Positive @DefaultValue("52000000") long maxPixels) {

}
