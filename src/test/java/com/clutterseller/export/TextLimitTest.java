package com.clutterseller.export;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class TextLimitTest {

	@ParameterizedTest
	@CsvSource({
			"Kurtka zimowa, 13, Kurtka zimowa",
			"Kurtka zimowa Zara, 13, Kurtka zimowa",
			"Kurtka zimowa Zara, 14, Kurtka zimowa",
			"Kurtka zimowa Zara, 12, Kurtka",
			"Konstantynopolitanka, 5, Konst",
			"abcd😀ef, 5, abcd",
			"abcd😀ef, 6, abcd😀" })
	void cutsBetweenWordsWherePossible(String text, int maxLength, String expected) {
		assertThat(TextLimit.apply(text, maxLength)).isEqualTo(expected);
	}

}
