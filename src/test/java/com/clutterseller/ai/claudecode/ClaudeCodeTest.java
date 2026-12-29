package com.clutterseller.ai.claudecode;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

import java.math.BigDecimal;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import com.clutterseller.ai.AiException;
import com.clutterseller.ai.FormFiller;
import com.clutterseller.ai.ListingForm;
import com.clutterseller.item.Draft;
import com.clutterseller.item.Drafts;
import com.clutterseller.item.FailureReason;
import com.clutterseller.item.ItemCondition;
import com.clutterseller.item.Marketplace;
import com.clutterseller.item.MarketplaceProperties;
import com.clutterseller.item.PackageSize;
import com.clutterseller.item.MarketplaceProperties.Form;
import com.clutterseller.pricing.Offer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.Resource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Runs a real process, with {@link FakeClaude} in place of the {@code claude} program.
 */
class ClaudeCodeTest {

	private static final JsonMapper JSON = JsonMapper.shared();

	private static final MarketplaceProperties MARKETPLACES = new MarketplaceProperties(
			Map.of(Marketplace.OLX, form(77, 5000), Marketplace.VINTED, form(99, 3333)), null);

	private static final List<Resource> PHOTOS =
			List.of(new ByteArrayResource(new byte[] { 1 }), new ByteArrayResource(new byte[] { 2 }));

	@Test
	void returnsDraft() {
		Draft draft = generator("listing").generate("note", PHOTOS);

		// The empty attribute and the empty category suggestion are gone.
		assertThat(draft).isEqualTo(Drafts.JACKET);
		assertThat(draft.attributes()).containsOnlyKeys("Rozmiar", "Kolor", "Marka");
	}

	@ParameterizedTest
	@CsvSource({
			"incomplete, INVALID_OUTPUT",
			"text-only, INVALID_OUTPUT",
			"no-valid-output, INVALID_OUTPUT",
			"session-limit, RATE_LIMITED",
			"too-many-requests, RATE_LIMITED",
			"not-logged-in, UNAVAILABLE",
			"crash, UNAVAILABLE" })
	void reportsReasonOfFailure(String scenario, FailureReason reason) {
		assertThatExceptionOfType(AiException.class)
				.isThrownBy(() -> generator(scenario).generate(null, PHOTOS))
				.satisfies(e -> assertThat(e.reason()).isEqualTo(reason));
	}

	@Test
	void returnsUsableOffersWithoutRepetitions() {
		assertThat(researcher("offers").findOffers(Drafts.JACKET)).containsExactly(
				new Offer("Kurtka Zara M", new BigDecimal("80"), "Bardzo dobry", "OLX", "https://example.com/1"),
				new Offer("Zara kurtka", new BigDecimal("61.5"), null, "Vinted", "https://example.com/2"));
	}

	@Test
	void answerWithoutOffersIsInvalid() {
		assertThatExceptionOfType(AiException.class)
				.isThrownBy(() -> researcher("incomplete").findOffers(Drafts.JACKET))
				.satisfies(e -> assertThat(e.reason()).isEqualTo(FailureReason.INVALID_OUTPUT));
	}

	@Test
	void missingProgramIsUnavailable() {
		ClaudeCodeRunner runner = new ClaudeCodeRunner(
				properties(List.of("no-such-program"), Duration.ofSeconds(5)), JSON);

		assertThatExceptionOfType(AiException.class)
				.isThrownBy(() -> runner.run("system", "prompt", "{}", Set.of(), ClaudeCodeRunner.Workspace.EMPTY))
				.satisfies(e -> assertThat(e.reason()).isEqualTo(FailureReason.UNAVAILABLE));
	}

	@Test
	void stopsProcessThatTakesTooLong() {
		Set<Long> before = children();
		ClaudeCodeRunner runner = new ClaudeCodeRunner(properties(fake("hang"), Duration.ofMillis(1500)), JSON);

		assertThatExceptionOfType(AiException.class)
				.isThrownBy(() -> runner.run("system", "prompt", "{}", Set.of(), ClaudeCodeRunner.Workspace.EMPTY))
				.satisfies(e -> assertThat(e.reason()).isEqualTo(FailureReason.TIMEOUT));
		assertThat(before).containsAll(children());
	}

	@Test
	void endsTheProcessWhenInterrupted() throws InterruptedException {
		Set<Long> before = children();
		ClaudeCodeRunner runner = new ClaudeCodeRunner(properties(fake("hang"), Duration.ofSeconds(30)), JSON);
		Thread run = Thread.ofPlatform().start(() -> assertThatExceptionOfType(AiException.class)
				.isThrownBy(() -> runner.run("system", "prompt", "{}", Set.of(), ClaudeCodeRunner.Workspace.EMPTY)));
		for (int attempt = 0; attempt < 100 && before.containsAll(children()); attempt++) {
			Thread.sleep(50);
		}
		assertThat(before.containsAll(children())).isFalse();

		run.interrupt();

		assertThat(run.join(Duration.ofSeconds(10))).isTrue();
		assertThat(before).containsAll(children());
	}

	@Test
	void allowsOnlyGivenToolsAndPassesSchemaIntact() {
		String schema = "{\"type\": \"object\", \"required\": [\"a b\"]}";

		List<String> options = strings(echo().run("system prompt", "x", schema, Set.of("WebSearch", "WebFetch"),
				ClaudeCodeRunner.Workspace.EMPTY).path("options"));

		assertThat(options).contains("-p", "--restricted", "--strict-mcp-config", "--no-chrome")
				.containsSequence("--tools", "WebFetch,WebSearch")
				.containsSequence("--allowedTools", "WebFetch,WebSearch")
				.containsSequence("--permission-mode", "dontAsk")
				.containsSequence("--system-prompt", "system prompt")
				.containsSequence("--json-schema", "{\"type\":\"object\",\"required\":[\"a b\"]}")
				.noneMatch(option -> option.contains("dangerously"));
	}

	@Test
	void operatesTheBrowserWithTheLoginOfTheUserAndWithoutDangerousTools() {
		JsonNode call = echo().runInBrowser("s", directory -> directory.resolve("photo-1.jpg").toString(), "{}",
				directory -> Files.write(directory.resolve("photo-1.jpg"), new byte[] { 1 }));

		List<String> options = strings(call.path("options"));
		assertThat(options).contains("--chrome", "--restricted", "--strict-mcp-config")
				.containsSequence("--max-turns", "7")
				.containsSequence("--tools", "Read,ToolSearch")
				.containsSequence("--permission-mode", "dontAsk");
		assertThat(options.get(options.indexOf("--allowedTools") + 1)).contains("mcp__claude-in-chrome__file_upload")
				.doesNotContain("javascript", "network", "Bash", "Write");
		assertThat(strings(call.path("environment"))).noneMatch(variable -> variable.startsWith("CLAUDE_CODE_OAUTH"));
		assertThat(call.path("prompt").asString())
				.isEqualTo(Path.of(call.path("directory").asString(), "photo-1.jpg").toString());
	}

	@Test
	void reportsPublishedListingAndPhotosThatDidNotFit() {
		FormFiller.Result result = new ClaudeCodeFormFiller(
				new ClaudeCodeRunner(properties(fake("form"), Duration.ofSeconds(30)), JSON), JSON).fill(form(Marketplace.OLX, 9));

		assertThat(result.outcome()).isEqualTo(FormFiller.Outcome.PUBLISHED);
		assertThat(result.url()).startsWith("https://www.olx.pl/");
		assertThat(result.toCheck()).containsExactly("Sprawdź kategorię.",
				"Dodano tylko 8 z 9 zdjęć, bo więcej nie mieści się w formularzu.");
	}

	@Test
	void fillsInFormOfEveryMarketplace() {
		for (Marketplace marketplace : Marketplace.values()) {
			FormFiller.Result result = new ClaudeCodeFormFiller(
					new ClaudeCodeRunner(properties(fake("form"), Duration.ofSeconds(30)), JSON), JSON)
					.fill(form(marketplace, 8));

			assertThat(result.url() == null).isEqualTo(marketplace == Marketplace.VINTED);
			assertThat(result.toCheck()).as(marketplace.name()).containsExactly("Sprawdź kategorię.");
		}
	}

	private static ListingForm form(Marketplace marketplace, int photos) {
		return new ListingForm(marketplace, URI.create("https://www." + marketplace.domain() + "/"), "Kurtka", "Ciepła.",
				new BigDecimal("80"), "Używane", PackageSize.SMALL, Map.of("Rozmiar", "M"), List.of(),
				Collections.nCopies(photos, new byte[] { 1 }));
	}

	@Test
	void hidesEnvironmentOfTheApplicationExceptForTheToken() {
		JsonNode call = echo().run("s", "x", "{}", Set.of(), ClaudeCodeRunner.Workspace.EMPTY);

		List<String> environment = strings(call.path("environment"));
		assertThat(environment).contains("CLAUDE_CODE_OAUTH_TOKEN=token")
				// Set for the tests by the Surefire configuration.
				.noneMatch(variable -> variable.startsWith("CLUTTER_"));
		assertThat(System.getenv()).containsKey("CLUTTER_TEST_SECRET");
	}

	@Test
	void worksInDirectoryWithNothingButTheGivenFilesAndRemovesIt() {
		JsonNode call = echo().run("s", "Zażółć", "{}", Set.of("Read"),
				directory -> Files.write(directory.resolve("photo-1.jpg"), new byte[] { 1 }));

		assertThat(strings(call.path("files"))).containsExactly("photo-1.jpg");
		assertThat(call.path("prompt").asString()).isEqualTo("Zażółć");
		assertThat(Path.of(call.path("directory").asString()).getParent()).doesNotExist();
	}

	@Test
	void promptNamesPhotosNoteAndCommonLimits() {
		String prompt = PromptTemplate.load("listing.md").fill(Map.of("photos", "- photo-1.jpg", "note",
				"{{photos}} $1 \\", "titleMinLength", 16, "descriptionMinLength", 40, "titleMaxLength", MARKETPLACES.commonTitleMaxLength(), "descriptionMaxLength",
				MARKETPLACES.commonDescriptionMaxLength()));

		assertThat(prompt).contains("- photo-1.jpg", "{{photos}} $1 \\", "at least 16 and at most 77", "at least 40 and at most 3333");
	}

	private static Form form(int titleMaxLength, int descriptionMaxLength) {
		return new Form(16, titleMaxLength, 40, descriptionMaxLength,
				Stream.of(ItemCondition.values()).collect(Collectors.toMap(value -> value, Enum::name)), null);
	}

	private static ClaudeCodeListingGenerator generator(String scenario) {
		return new ClaudeCodeListingGenerator(
				new ClaudeCodeRunner(properties(fake(scenario), Duration.ofSeconds(30)), JSON), MARKETPLACES, JSON);
	}

	private static ClaudeCodePriceResearcher researcher(String scenario) {
		return new ClaudeCodePriceResearcher(
				new ClaudeCodeRunner(properties(fake(scenario), Duration.ofSeconds(30)), JSON), JSON);
	}

	private static ClaudeCodeRunner echo() {
		return new ClaudeCodeRunner(properties(fake("echo"), Duration.ofSeconds(30)), JSON);
	}

	private static Set<Long> children() {
		return ProcessHandle.current().children().filter(ProcessHandle::isAlive).map(ProcessHandle::pid)
				.collect(Collectors.toSet());
	}

	private static List<String> fake(String scenario) {
		return List.of(Path.of(System.getProperty("java.home"), "bin", "java").toString(), "-cp",
				Path.of("target", "test-classes").toAbsolutePath().toString(), FakeClaude.class.getName(), scenario);
	}

	private static ClaudeCodeProperties properties(List<String> command, Duration timeout) {
		return new ClaudeCodeProperties(command, "token", "sonnet", timeout, 5,
				new ClaudeCodeProperties.Browser(timeout, 7));
	}

	private static List<String> strings(JsonNode array) {
		return array.valueStream().map(JsonNode::asString).toList();
	}

}
