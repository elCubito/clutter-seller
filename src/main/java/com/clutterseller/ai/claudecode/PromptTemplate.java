package com.clutterseller.ai.claudecode;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.springframework.core.io.ClassPathResource;

/**
 * Text from {@code src/main/resources/prompts} with <code>{{name}}</code> placeholders.
 */
record PromptTemplate(String text) {

	private static final Pattern PLACEHOLDER = Pattern.compile("\\{\\{(\\w+)}}");

	static PromptTemplate load(String fileName) {
		try {
			return new PromptTemplate(new ClassPathResource("prompts/" + fileName)
					.getContentAsString(StandardCharsets.UTF_8));
		}
		catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	/** Replaces all placeholders in one pass, so that a value which looks like a placeholder stays as it is. */
	String fill(Map<String, ?> values) {
		return PLACEHOLDER.matcher(text).replaceAll(match -> {
			Object value = values.get(match.group(1));
			if (value == null) {
				throw new IllegalArgumentException("No value for " + match.group());
			}
			return Matcher.quoteReplacement(value.toString());
		});
	}

}
