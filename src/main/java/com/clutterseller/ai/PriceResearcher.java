package com.clutterseller.ai;

import java.util.List;

import com.clutterseller.item.Draft;
import com.clutterseller.pricing.Offer;

/**
 * Port to the AI that looks for similar offers on the web.
 */
public interface PriceResearcher {

	/**
	 * Finds offers of the same or very similar items. Blocks for as long as it takes, possibly minutes.
	 * @return offers in no particular order, possibly none
	 * @throws AiException when there is no usable result
	 */
	List<Offer> findOffers(Draft draft);

}
