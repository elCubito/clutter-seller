package com.clutterseller.item;

import java.util.List;

/**
 * Suggested category on one marketplace. Only a hint for the owner, never checked against the real categories.
 * @param path segments from the most general one, e.g. Moda, Ubrania damskie, Kurtki
 * @param alternatives other paths worth considering, possibly none
 */
public record CategorySuggestion(List<String> path, List<List<String>> alternatives) {

	public CategorySuggestion {
		path = List.copyOf(path);
		alternatives = alternatives == null ? List.of() : alternatives.stream().map(List::copyOf).toList();
	}

}
