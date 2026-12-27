package com.clutterseller.item;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class MarketplaceTest {

	@ParameterizedTest
	@CsvSource({
			"OLX,    https://www.olx.pl/d/oferta/kurtka-1.html",
			"OLX,    https://olx.pl/oferta/1",
			"OLX,    https://m.olx.pl/oferta/1?reason=x#top",
			"OLX,    HTTPS://WWW.OLX.PL/oferta/1",
			"VINTED, https://www.vinted.pl/items/1-kurtka" })
	void acceptsPagesOfMarketplace(Marketplace marketplace, String url) {
		assertThat(marketplace.requireListingUrl(url)).isEqualTo(url);
	}

	@ParameterizedTest
	@ValueSource(strings = {
			"http://www.olx.pl/oferta/1",
			"javascript:alert(1)//www.olx.pl/oferta/1",
			"//www.olx.pl/oferta/1",
			"www.olx.pl/oferta/1",
			"https://www.vinted.pl/items/1",
			"https://www.olx.pl.example.com/oferta/1",
			"https://notolx.pl/oferta/1",
			"https://example.com/www.olx.pl/oferta/1",
			"https://www.olx.pl@example.com/oferta/1",
			"https://user@www.olx.pl/oferta/1",
			"https://www.olx.pl:8443/oferta/1",
			"https://www.olx.pl",
			"https://www.olx.pl/",
			"https://www.olx.pl/oferta 1",
			"https:oferta",
			"" })
	void rejectsEverythingElse(String url) {
		assertThatThrownBy(() -> Marketplace.OLX.requireListingUrl(url))
				.isInstanceOf(InvalidListingUrlException.class);
	}

	@Test
	void stripsWhitespaceFromPastedLink() {
		assertThat(Marketplace.OLX.requireListingUrl("  https://www.olx.pl/oferta/1\n"))
				.isEqualTo("https://www.olx.pl/oferta/1");
	}

	@Test
	void rejectsLinkThatDoesNotFitInDatabase() {
		String url = "https://www.olx.pl/" + "x".repeat(Marketplace.URL_MAX_LENGTH);

		assertThatThrownBy(() -> Marketplace.OLX.requireListingUrl(url))
				.isInstanceOf(InvalidListingUrlException.class);
	}

}
