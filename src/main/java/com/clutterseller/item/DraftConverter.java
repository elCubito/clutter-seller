package com.clutterseller.item;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;
import tools.jackson.databind.json.JsonMapper;

/**
 * Stores a draft as JSON in a text column. Not as {@code jsonb}, which does not keep the order of attributes.
 */
@Converter
class DraftConverter implements AttributeConverter<Draft, String> {

	private static final JsonMapper JSON = JsonMapper.shared();

	@Override
	public String convertToDatabaseColumn(Draft draft) {
		return draft == null ? null : JSON.writeValueAsString(draft);
	}

	@Override
	public Draft convertToEntityAttribute(String json) {
		return json == null ? null : JSON.readValue(json, Draft.class);
	}

}
