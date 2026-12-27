package com.clutterseller.export;

import java.util.Locale;

import com.clutterseller.item.Marketplace;
import org.springframework.core.convert.converter.Converter;
import org.springframework.stereotype.Component;

/** Lets addresses contain lower-case names, as in {@code target=olx}. */
@Component
class MarketplaceConverter implements Converter<String, Marketplace> {

	@Override
	public Marketplace convert(String source) {
		return Marketplace.valueOf(source.strip().toUpperCase(Locale.ROOT));
	}

}
