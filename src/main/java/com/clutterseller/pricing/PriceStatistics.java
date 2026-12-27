package com.clutterseller.pricing;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

/**
 * Statistics of prices in PLN, after leaving out those that are far from the rest.
 * @param count number of prices taken into account
 * @param rejected number of prices left out as outliers
 */
public record PriceStatistics(int count, int rejected, BigDecimal min, BigDecimal max, BigDecimal average,
		BigDecimal median, BigDecimal lowerQuartile, BigDecimal upperQuartile) {

	/** With fewer prices the quartiles say too little to call any of them an outlier. */
	private static final int MIN_COUNT_FOR_OUTLIERS = 4;

	private static final BigDecimal OUTLIER_RANGE = new BigDecimal("1.5");

	/** Part of the median. Without it, many equal prices would make every other one an outlier. */
	private static final BigDecimal MIN_OUTLIER_MARGIN = new BigDecimal("0.25");

	private static final BigDecimal SMALL_PRICE = new BigDecimal("50");

	/**
	 * Calculates the statistics.
	 * @return empty when there are no prices
	 */
	public static Optional<PriceStatistics> of(Collection<BigDecimal> prices) {
		if (prices.isEmpty()) {
			return Optional.empty();
		}
		List<BigDecimal> sorted = prices.stream().sorted().toList();
		List<BigDecimal> kept = withoutOutliers(sorted);
		BigDecimal sum = kept.stream().reduce(BigDecimal.ZERO, BigDecimal::add);
		return Optional.of(new PriceStatistics(kept.size(), sorted.size() - kept.size(), money(kept.getFirst()),
				money(kept.getLast()), sum.divide(BigDecimal.valueOf(kept.size()), 2, RoundingMode.HALF_UP),
				money(quantile(kept, "0.5")), money(quantile(kept, "0.25")), money(quantile(kept, "0.75"))));
	}

	/**
	 * Price to offer the item at: the median in round numbers, to 1 zł for cheap items and to 5 zł for others.
	 */
	public BigDecimal suggestedPrice() {
		BigDecimal step = median.compareTo(SMALL_PRICE) < 0 ? BigDecimal.ONE : BigDecimal.valueOf(5);
		return median.divide(step, 0, RoundingMode.HALF_UP).multiply(step).max(BigDecimal.ONE);
	}

	/** Tukey's fences: drops what lies further than 1.5 of the interquartile range beyond the quartiles. */
	private static List<BigDecimal> withoutOutliers(List<BigDecimal> sorted) {
		if (sorted.size() < MIN_COUNT_FOR_OUTLIERS) {
			return sorted;
		}
		BigDecimal lower = quantile(sorted, "0.25");
		BigDecimal upper = quantile(sorted, "0.75");
		BigDecimal margin = upper.subtract(lower).multiply(OUTLIER_RANGE)
				.max(quantile(sorted, "0.5").multiply(MIN_OUTLIER_MARGIN));
		return sorted.stream()
				.filter(price -> price.compareTo(lower.subtract(margin)) >= 0
						&& price.compareTo(upper.add(margin)) <= 0)
				.toList();
	}

	/** Interpolates linearly between the two nearest values, like spreadsheets do. */
	private static BigDecimal quantile(List<BigDecimal> sorted, String fraction) {
		BigDecimal position = new BigDecimal(fraction).multiply(BigDecimal.valueOf(sorted.size() - 1L));
		int index = position.intValue();
		BigDecimal value = sorted.get(index);
		if (index + 1 == sorted.size()) {
			return value;
		}
		BigDecimal rest = position.subtract(BigDecimal.valueOf(index));
		return value.add(sorted.get(index + 1).subtract(value).multiply(rest));
	}

	private static BigDecimal money(BigDecimal value) {
		return value.setScale(2, RoundingMode.HALF_UP);
	}

}
