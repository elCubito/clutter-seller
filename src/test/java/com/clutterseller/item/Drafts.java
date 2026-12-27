package com.clutterseller.item;

import java.util.List;
import java.util.Map;

public final class Drafts {

	public static final Draft JACKET = new Draft("Kurtka zimowa Zara M", "Ciepła kurtka.\nMała plamka na rękawie.",
			ItemCondition.GOOD, PackageSize.MEDIUM, Map.of("Marka", "Zara", "Rozmiar", "M"),
			Map.of(Marketplace.OLX, new CategorySuggestion(List.of("Moda", "Ubrania damskie", "Kurtki"),
					List.of(List.of("Moda", "Ubrania męskie", "Kurtki")))),
			List.of("kurtka zimowa zara m"));

	private Drafts() {
	}

}
