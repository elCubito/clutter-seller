package com.clutterseller.ai;

import java.util.List;

import com.clutterseller.item.Draft;
import org.springframework.core.io.Resource;

/**
 * Port to the AI that writes a listing based on photos.
 */
public interface ListingGenerator {

	/**
	 * Generates a draft. Blocks for as long as it takes, possibly minutes.
	 * @param note what the owner wrote about the item, or null
	 * @param photos JPEG files without metadata, main photo first
	 * @throws AiException when there is no usable result
	 */
	Draft generate(String note, List<Resource> photos);

}
