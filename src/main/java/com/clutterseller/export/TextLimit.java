package com.clutterseller.export;

/**
 * Last resort for texts longer than a form accepts; normally AI and the owner keep to the limits.
 */
final class TextLimit {

	private TextLimit() {
	}

	/**
	 * Shortens a text to at most {@code maxLength} characters, counted like the {@code maxlength} attribute in HTML.
	 * Cuts between words, or inside one when it alone is too long.
	 */
	static String apply(String text, int maxLength) {
		if (text.length() <= maxLength) {
			return text;
		}
		int end = maxLength;
		while (end > 0 && !Character.isWhitespace(text.charAt(end))) {
			end--;
		}
		if (text.substring(0, end).isBlank()) {
			// Not in the middle of a character that takes two places, such as an emoji.
			end = Character.isLowSurrogate(text.charAt(maxLength)) ? maxLength - 1 : maxLength;
		}
		return text.substring(0, end).stripTrailing();
	}

}
