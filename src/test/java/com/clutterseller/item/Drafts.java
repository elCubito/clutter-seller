package com.clutterseller.item;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class Drafts {

	public static final Draft JACKET = new Draft("Kurtka zimowa Zara M", "Ciepła kurtka na zimę.\nMała plamka na rękawie.",
			ItemCondition.GOOD, PackageSize.MEDIUM, attributes(),
			Map.of(Marketplace.OLX, new CategorySuggestion(List.of("Moda", "Ubrania damskie", "Kurtki"),
					List.of(List.of("Moda", "Ubrania męskie", "Kurtki")))),
			List.of("kurtka zimowa zara m"));

	/** In an order that is neither alphabetical nor by length. */
	private static Map<String, String> attributes() {
		Map<String, String> attributes = new LinkedHashMap<>();
		attributes.put("Rozmiar", "M");
		attributes.put("Kolor", "Granatowy");
		attributes.put("Marka", "Zara");
		return attributes;
	}

	private Drafts() {
	}

}
