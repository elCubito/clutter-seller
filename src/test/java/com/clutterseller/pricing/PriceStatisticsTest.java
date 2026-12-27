package com.clutterseller.pricing;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.List;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class PriceStatisticsTest {

	@Test
	void nothingToSayWithoutPrices() {
		assertThat(PriceStatistics.of(List.of())).isEmpty();
	}

	@Test
	void singlePriceIsEveryStatistic() {
		assertThat(of("40")).isEqualTo(statistics(1, 0, "40.00", "40.00", "40.00", "40.00", "40.00", "40.00"));
	}

	@Test
	void medianOfTwoPricesLiesBetweenThem() {
		assertThat(of("50", "20")).isEqualTo(statistics(2, 0, "20.00", "50.00", "35.00", "35.00", "27.50", "42.50"));
	}

	@Test
	void orderOfPricesDoesNotMatter() {
		// The same as QUARTILE.INC in a spreadsheet.
		assertThat(of("50", "10", "40", "20", "30"))
				.isEqualTo(statistics(5, 0, "10.00", "50.00", "30.00", "30.00", "20.00", "40.00"));
	}

	@Test
	void averageIsRoundedToGrosze() {
		assertThat(of("10", "10", "11").average()).isEqualTo("10.33");
	}

	@Test
	void leavesOutPricesFarFromTheRest() {
		PriceStatistics statistics = of("1", "90", "100", "100", "110", "120", "5000");

		assertThat(statistics.count()).isEqualTo(5);
		assertThat(statistics.rejected()).isEqualTo(2);
		assertThat(statistics.min()).isEqualTo("90.00");
		assertThat(statistics.max()).isEqualTo("120.00");
		assertThat(statistics.median()).isEqualTo("100.00");
	}

	@Test
	void keepsPriceExactlyAtTheLimit() {
		// Quartiles 20 and 40, so the limits are -10 and 70.
		assertThat(of("10", "20", "30", "40", "70").rejected()).isZero();
		assertThat(of("10", "20", "30", "40", "70.01").rejected()).isEqualTo(1);
	}

	@Test
	void repeatedPriceDoesNotMakeSimilarOnesOutliers() {
		PriceStatistics statistics = of("90", "100", "100", "100", "110", "5000");

		assertThat(statistics.rejected()).isEqualTo(1);
		assertThat(statistics.min()).isEqualTo("90.00");
		assertThat(statistics.max()).isEqualTo("110.00");
	}

	@Test
	void threePricesAreTooFewForOutliers() {
		assertThat(of("10", "11", "1000").rejected()).isZero();
	}

	@ParameterizedTest
	@CsvSource({ "0.30, 1", "7.40, 7", "49.49, 49", "49.99, 50", "52.49, 50", "52.50, 55", "1234, 1235" })
	void suggestsMedianInRoundNumbers(String price, BigDecimal suggested) {
		assertThat(of(price).suggestedPrice()).isEqualByComparingTo(suggested);
	}

	private static PriceStatistics of(String... prices) {
		return PriceStatistics.of(Stream.of(prices).map(BigDecimal::new).toList()).orElseThrow();
	}

	private static PriceStatistics statistics(int count, int rejected, String min, String max, String average,
			String median, String lowerQuartile, String upperQuartile) {
		return new PriceStatistics(count, rejected, new BigDecimal(min), new BigDecimal(max), new BigDecimal(average),
				new BigDecimal(median), new BigDecimal(lowerQuartile), new BigDecimal(upperQuartile));
	}

}
