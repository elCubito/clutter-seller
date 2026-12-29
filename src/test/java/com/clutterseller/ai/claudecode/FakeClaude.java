package com.clutterseller.ai.claudecode;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;

/**
 * Stands in for the {@code claude} program in tests. The first argument selects the scenario, the others are the
 * arguments that the application passes to the real program. Uses nothing outside the JDK.
 */
public final class FakeClaude {

	/** Real shape of an answer of Claude Code 2.1.358, without the usage statistics. */
	private static final String RESULT = """
			{"type":"result","subtype":"%s","is_error":%s,"api_error_status":%s,"duration_ms":4272,"num_turns":3,\
			"result":"%s","permission_denials":[]%s}""";

	static final String LISTING = """
			{"title":"Kurtka zimowa Zara M","description":"Ciepła kurtka na zimę.\\nMała plamka na rękawie.",\
			"condition":"GOOD","packageSize":"MEDIUM",\
			"attributes":[{"label":"Rozmiar","value":"M"},{"label":"Kolor","value":"Granatowy"},{"label":"Marka","value":"Zara"},{"label":"Model","value":" "}],\
			"categories":{"olx":{"path":["Moda","Ubrania damskie","Kurtki"],"alternatives":[["Moda","Ubrania męskie","Kurtki"]]},\
			"vinted":{"path":[],"alternatives":[]}},\
			"searchPhrases":["kurtka zimowa zara m"]}""";

	/** The third one is unusable and the last one repeats the first. */
	static final String OFFERS = """
			{"offers":[\
			{"title":"Kurtka Zara M","price":80,"condition":"Bardzo dobry","source":"OLX","url":"https://example.com/1"},\
			{"title":"Zara kurtka","price":61.5,"condition":null,"source":"Vinted","url":"https://example.com/2"},\
			{"title":"Hack","price":1,"condition":null,"source":"OLX","url":"javascript:alert(1)"},\
			{"title":"Gratis","price":0,"condition":null,"source":"OLX","url":"https://example.com/3"},\
			{"title":"Kurtka Zara M","price":80,"condition":null,"source":"OLX","url":"https://example.com/1"}]}""";

	static final String FORM = """
			{"status":"PUBLISHED","url":%s,"toCheck":["Sprawdź kategorię."]}""";

	private FakeClaude() {
	}

	public static void main(String[] args) throws Exception {
		List<String> options = Arrays.asList(args).subList(1, args.length);
		switch (args[0]) {
			case "listing" -> print("success", false, null, "", LISTING);
			case "offers" -> print("success", false, null, "", OFFERS);
			// Tells the kinds of work apart, for the end-to-end tests.
			case "all" -> print("success", false, null, "",
					options.contains("--chrome") ? publishedForm() : options.contains("Read") ? LISTING : OFFERS);
			case "form" -> print("success", false, null, "", publishedForm());
			case "echo" -> print("success", false, null, "", describeCall(options));
			case "incomplete" -> print("success", false, null, "", "{\"title\":\"Kurtka\"}");
			case "text-only" -> print("success", false, null, "I cannot help with that.", null);
			case "no-valid-output" -> print("error_max_structured_output_retries", true, null, "", null);
			case "session-limit" -> print("success", true, null, "You've hit your session limit · resets 3:45pm", null);
			case "too-many-requests" -> print("success", true, 429, "Request rejected (429)", null);
			case "not-logged-in" -> print("success", true, null, "Not logged in · Please run /login", null);
			case "crash" -> {
				System.err.println("error: unknown option");
				System.exit(1);
			}
			case "hang" -> Thread.sleep(60_000);
			default -> throw new IllegalArgumentException(args[0]);
		}
	}

	/** Sees the link of the new listing only on OLX. */
	private static String publishedForm() throws IOException {
		String prompt = new String(System.in.readAllBytes(), StandardCharsets.UTF_8);
		return FORM.formatted(prompt.contains("https://www.olx.pl/") ? quote("https://www.olx.pl/" + UUID.randomUUID()) : null);
	}

	private static void print(String subtype, boolean error, Integer status, String result, String structuredOutput) {
		String json = RESULT.formatted(subtype, error, status, result,
				structuredOutput == null ? "" : ",\"structured_output\":" + structuredOutput);
		System.out.writeBytes(json.getBytes(StandardCharsets.UTF_8));
		System.out.flush();
	}

	private static String describeCall(List<String> options) throws IOException {
		String prompt = new String(System.in.readAllBytes(), StandardCharsets.UTF_8);
		try (Stream<Path> files = Files.list(Path.of("."))) {
			return "{\"options\":%s,\"files\":%s,\"environment\":%s,\"directory\":%s,\"prompt\":%s}".formatted(
					array(options), array(files.map(file -> file.getFileName().toString()).sorted().toList()),
					array(System.getenv().entrySet().stream().map(entry -> entry.getKey() + "=" + entry.getValue())
							.toList()),
					quote(Path.of("").toAbsolutePath().toString()), quote(prompt));
		}
	}

	private static String array(List<String> values) {
		return "[" + String.join(",", values.stream().map(FakeClaude::quote).toList()) + "]";
	}

	private static String quote(String value) {
		return '"' + value.replace("\\", "\\\\").replace("\"", "\\\"").replace("\r", "").replace("\n", "\\n") + '"';
	}

}
