package com.clutterseller.ai.claudecode;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import com.clutterseller.ai.AiException;
import com.clutterseller.ai.PriceResearcher;
import com.clutterseller.item.Draft;
import com.clutterseller.item.FailureReason;
import com.clutterseller.pricing.Offer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@Component
class ClaudeCodePriceResearcher implements PriceResearcher {

	private static final Logger log = LoggerFactory.getLogger(ClaudeCodePriceResearcher.class);

	private static final String SYSTEM_PROMPT = "You look up prices of used items on the Polish market. "
			+ "You answer only with the requested structured output.";

	private final ClaudeCodeRunner runner;

	private final JsonMapper jsonMapper;

	private final PromptTemplate prompt = PromptTemplate.load("prices.md");

	private final String schema = PromptTemplate.load("prices-schema.json").text();

	ClaudeCodePriceResearcher(ClaudeCodeRunner runner, JsonMapper jsonMapper) {
		this.runner = runner;
		this.jsonMapper = jsonMapper;
	}

	@Override
	public List<Offer> findOffers(Draft draft) {
		String filledPrompt = prompt.fill(Map.of(
				"title", draft.title(),
				"condition", draft.condition(),
				"attributes", draft.attributes().entrySet().stream()
						.map(attribute -> attribute.getKey() + ": " + attribute.getValue())
						.collect(Collectors.joining("\n")),
				"searchPhrases", String.join("\n", draft.searchPhrases())));
		// No Read here: a run that sees foreign web pages gets no access to any files.
		JsonNode output = runner.run(SYSTEM_PROMPT, filledPrompt, schema, Set.of("WebSearch", "WebFetch"),
				ClaudeCodeRunner.Workspace.EMPTY);
		try {
			return usable(jsonMapper.treeToValue(output, FoundOffers.class).offers());
		}
		catch (JacksonException | NullPointerException e) {
			throw new AiException(FailureReason.INVALID_OUTPUT, "Unusable offers: " + e.getMessage(), e);
		}
	}

	/** One bad offer is no reason to lose the others. Repeated links would count twice in the statistics. */
	private static List<Offer> usable(List<FoundOffer> found) {
		Map<String, Offer> byUrl = new LinkedHashMap<>();
		for (FoundOffer offer : found) {
			try {
				byUrl.putIfAbsent(offer.url(), offer.toOffer());
			}
			catch (IllegalArgumentException | NullPointerException e) {
				log.info("Skipping an unusable offer: {}", e.getMessage());
			}
		}
		return new ArrayList<>(byUrl.values());
	}

	/** Mirrors {@code prompts/prices-schema.json}. */
	private record FoundOffers(List<FoundOffer> offers) {
	}

	private record FoundOffer(String title, BigDecimal price, String condition, String source, String url) {

		Offer toOffer() {
			return new Offer(title, price, condition, source, url);
		}

	}

}
