package com.clutterseller.pricing;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import com.clutterseller.item.FailureReason;

/**
 * What is known about prices of similar items.
 * @param statistics null when no offers were found
 * @param suggestedPrice null when no offers were found
 * @param offers cheapest first
 */
public record PriceDetails(PriceResearchStatus status, FailureReason failureReason, PriceStatistics statistics,
		BigDecimal suggestedPrice, List<Offer> offers, Instant updatedAt) {
}
