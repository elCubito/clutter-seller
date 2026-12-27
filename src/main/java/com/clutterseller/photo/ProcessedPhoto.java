package com.clutterseller.photo;

/**
 * A sanitized photo ready to be stored: upright JPEGs without any metadata from the upload.
 *
 * @param width width of {@code image} in pixels
 * @param height height of {@code image} in pixels
 */
public record ProcessedPhoto(byte[] image, byte[] thumbnail, int width, int height) {

}
