package com.clutterseller.form;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

import java.net.URI;
import java.util.Map;
import java.util.UUID;

import com.clutterseller.form.FormFillingException.Reason;
import com.clutterseller.item.Marketplace;
import org.junit.jupiter.api.Test;

class FormFillingDisabledTest {

	private final FormProperties disabled = new FormProperties(false,
			Map.of(Marketplace.OLX, URI.create("https://example.com/")));

	@Test
	void refusesToStart() {
		FormFillingService service = new FormFillingService(null, null, null, null, null, null, disabled, null, null);

		assertThatExceptionOfType(FormFillingException.class)
				.isThrownBy(() -> service.start(UUID.randomUUID(), Marketplace.OLX, false))
				.satisfies(e -> assertThat(e.reason()).isEqualTo(Reason.FORMS_UNSUPPORTED));
	}

	@Test
	void supportsOnlyMarketplacesWithAddress() {
		FormProperties enabled = new FormProperties(true, disabled.addresses());

		assertThat(disabled.supports(Marketplace.OLX)).isFalse();
		assertThat(enabled.supports(Marketplace.OLX)).isTrue();
		assertThat(enabled.supports(Marketplace.VINTED)).isFalse();
	}

}
