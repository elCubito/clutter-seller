package com.clutterseller.ai.claudecode;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import com.clutterseller.ai.AiException;
import com.clutterseller.ai.FormFiller;
import com.clutterseller.ai.ListingForm;
import com.clutterseller.item.FailureReason;
import com.clutterseller.item.Marketplace;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Works through the Claude extension in Chrome, so Chrome has to run on the same computer.
 */
@Component
class ClaudeCodeFormFiller implements FormFiller {

	private static final String SYSTEM_PROMPT = "You operate the browser of the owner carefully and do exactly what "
			+ "the task allows, nothing more.";

	/** How many photos the forms take. */
	private static final Map<Marketplace, Integer> MAX_PHOTOS = Map.of(Marketplace.OLX, 8, Marketplace.VINTED, 20);

	private final ClaudeCodeRunner runner;

	private final JsonMapper jsonMapper;

	private final String schema = PromptTemplate.load("form-schema.json").text();

	ClaudeCodeFormFiller(ClaudeCodeRunner runner, JsonMapper jsonMapper) {
		this.runner = runner;
		this.jsonMapper = jsonMapper;
	}

	@Override
	public Result fill(ListingForm form) {
		List<byte[]> photos = form.photos().stream().limit(MAX_PHOTOS.get(form.marketplace())).toList();
		PromptTemplate prompt = PromptTemplate
				.load("form-" + form.marketplace().name().toLowerCase(Locale.ROOT) + ".md");
		JsonNode output = runner.runInBrowser(SYSTEM_PROMPT, directory -> prompt.fill(Map.of(
				"address", form.address(),
				"item", describe(form),
				// The browser needs full paths.
				"photos", IntStream.range(0, photos.size())
						.mapToObj(index -> file(directory, index).toString())
						.collect(Collectors.joining("\n")))),
				schema, directory -> {
					for (int index = 0; index < photos.size(); index++) {
						Files.write(file(directory, index), photos.get(index));
					}
				});
		try {
			FilledForm filled = jsonMapper.treeToValue(output, FilledForm.class);
			List<String> toCheck = new ArrayList<>(filled.toCheck());
			if (photos.size() < form.photos().size()) {
				toCheck.add("Dodano tylko %d z %d zdjęć, bo więcej nie mieści się w formularzu."
						.formatted(photos.size(), form.photos().size()));
			}
			return new Result(Outcome.valueOf(filled.status()), filled.url(), List.copyOf(toCheck));
		}
		catch (JacksonException | IllegalArgumentException | NullPointerException e) {
			throw new AiException(FailureReason.INVALID_OUTPUT, "Unusable report: " + e.getMessage(), e);
		}
	}

	private String describe(ListingForm form) {
		Map<String, Object> item = new LinkedHashMap<>();
		item.put("title", form.title());
		item.put("description", form.description());
		item.put("price", form.price());
		item.put("condition", form.condition());
		item.put("packageSize", form.packageSize());
		item.put("attributes", form.attributes());
		item.put("categorySuggestions", form.categories());
		return jsonMapper.writerWithDefaultPrettyPrinter().writeValueAsString(item);
	}

	private static Path file(Path directory, int index) {
		return directory.resolve("photo-" + (index + 1) + ".jpg").toAbsolutePath();
	}

	/** Mirrors {@code prompts/form-schema.json}. */
	private record FilledForm(String status, String url, List<String> toCheck) {
	}

}
