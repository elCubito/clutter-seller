package com.clutterseller.ai.claudecode;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import com.clutterseller.ai.AiException;
import com.clutterseller.ai.ListingGenerator;
import com.clutterseller.item.CategorySuggestion;
import com.clutterseller.item.Draft;
import com.clutterseller.item.FailureReason;
import com.clutterseller.item.ItemCondition;
import com.clutterseller.item.Marketplace;
import com.clutterseller.item.MarketplaceProperties;
import com.clutterseller.item.PackageSize;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@Component
class ClaudeCodeListingGenerator implements ListingGenerator {

	private static final String SYSTEM_PROMPT = "You write honest classified ads for used items in natural Polish. "
			+ "You answer only with the requested structured output.";

	private final ClaudeCodeRunner runner;

	private final MarketplaceProperties marketplaces;

	private final JsonMapper jsonMapper;

	private final PromptTemplate prompt = PromptTemplate.load("listing.md");

	private final String schema = PromptTemplate.load("listing-schema.json").text();

	ClaudeCodeListingGenerator(ClaudeCodeRunner runner, MarketplaceProperties marketplaces, JsonMapper jsonMapper) {
		this.runner = runner;
		this.marketplaces = marketplaces;
		this.jsonMapper = jsonMapper;
	}

	@Override
	public Draft generate(String note, List<Resource> photos) {
		String filledPrompt = prompt.fill(Map.of(
				"photos", IntStream.range(0, photos.size())
						.mapToObj(index -> "- " + fileName(index))
						.collect(Collectors.joining("\n")),
				"note", note == null ? "(none)" : note,
				"titleMinLength", marketplaces.commonTitleMinLength(),
				"descriptionMinLength", marketplaces.commonDescriptionMinLength(),
				"titleMaxLength", marketplaces.commonTitleMaxLength(),
				"descriptionMaxLength", marketplaces.commonDescriptionMaxLength()));
		JsonNode output = runner.run(SYSTEM_PROMPT, filledPrompt, schema, Set.of("Read"),
				directory -> copy(photos, directory));
		try {
			return jsonMapper.treeToValue(output, GeneratedListing.class).toDraft();
		}
		catch (JacksonException | IllegalArgumentException | NullPointerException e) {
			throw new AiException(FailureReason.INVALID_OUTPUT, "Unusable draft: " + e.getMessage(), e);
		}
	}

	private static void copy(List<Resource> photos, Path directory) throws IOException {
		for (int index = 0; index < photos.size(); index++) {
			try (InputStream photo = photos.get(index).getInputStream()) {
				Files.copy(photo, directory.resolve(fileName(index)));
			}
		}
	}

	private static String fileName(int index) {
		return "photo-" + (index + 1) + ".jpg";
	}

	/** Mirrors {@code prompts/listing-schema.json}. */
	private record GeneratedListing(String title, String description, ItemCondition condition, PackageSize packageSize,
			List<Attribute> attributes, Categories categories, List<String> searchPhrases) {

		record Attribute(String label, String value) {
		}

		record Categories(CategorySuggestion olx, CategorySuggestion vinted) {
		}

		Draft toDraft() {
			Map<String, String> attributeMap = new LinkedHashMap<>();
			for (Attribute attribute : attributes) {
				if (StringUtils.hasText(attribute.label()) && StringUtils.hasText(attribute.value())) {
					attributeMap.putIfAbsent(attribute.label().strip(), attribute.value().strip());
				}
			}
			Map<Marketplace, CategorySuggestion> categoryMap = new EnumMap<>(Marketplace.class);
			categoryMap.put(Marketplace.OLX, categories.olx());
			categoryMap.put(Marketplace.VINTED, categories.vinted());
			categoryMap.values().removeIf(suggestion -> suggestion == null || suggestion.path().isEmpty());
			return new Draft(title, description, condition, packageSize, attributeMap, categoryMap, searchPhrases);
		}

	}

}
