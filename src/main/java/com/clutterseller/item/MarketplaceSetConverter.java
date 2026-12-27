package com.clutterseller.item;

import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;

/** Stores marketplaces as a list such as {@code OLX,VINTED}; no marketplaces as an empty text. */
@Converter
class MarketplaceSetConverter implements AttributeConverter<Set<Marketplace>, String> {

	@Override
	public String convertToDatabaseColumn(Set<Marketplace> marketplaces) {
		return marketplaces == null ? ""
				: marketplaces.stream().sorted().map(Enum::name).collect(Collectors.joining(","));
	}

	@Override
	public Set<Marketplace> convertToEntityAttribute(String names) {
		return names == null || names.isEmpty() ? Set.of()
				: Stream.of(names.split(",")).map(Marketplace::valueOf).collect(Collectors.toUnmodifiableSet());
	}

}
