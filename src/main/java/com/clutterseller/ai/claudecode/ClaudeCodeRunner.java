package com.clutterseller.ai.claudecode;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import com.clutterseller.ai.AiException;
import com.clutterseller.item.FailureReason;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.FileSystemUtils;
import org.springframework.util.StringUtils;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Runs {@code claude -p} once and returns its structured output.
 *
 * <p>Photos and web pages may contain text that tries to give instructions to the model, so a run gets only the
 * tools it needs, never one that executes commands or writes files. {@code --restricted} also keeps reading inside
 * the working directory and ignores the settings of the system user.
 */
@Component
class ClaudeCodeRunner {

	private static final Logger log = LoggerFactory.getLogger(ClaudeCodeRunner.class);

	/** Everything else is withheld, because the environment of the application contains its passwords. */
	private static final Set<String> PASSED_ENVIRONMENT = caseInsensitive("PATH", "HOME", "USER", "LANG", "LC_ALL", "TZ",
			"TMPDIR", "TEMP", "TMP", "CLAUDE_CONFIG_DIR", "HTTP_PROXY", "HTTPS_PROXY", "NO_PROXY", "SSL_CERT_FILE",
			"NODE_EXTRA_CA_CERTS",
			// Windows
			"USERPROFILE", "USERNAME", "APPDATA", "LOCALAPPDATA", "PROGRAMDATA", "SYSTEMROOT", "SYSTEMDRIVE", "COMSPEC",
			"PATHEXT");

	private static final Duration KEEP_AWAKE_INTERVAL = Duration.ofMinutes(1);

	private static final int HTTP_TOO_MANY_REQUESTS = 429;

	/**
	 * No tool that runs scripts in a page or reads its network traffic. Claude Code checks the steps inside a
	 * browser_batch against this list too (tried with 2.1.358: a batch with javascript_tool is refused).
	 */
	private static final Set<String> BROWSER_TOOLS = Stream
			.of("tabs_context_mcp", "tabs_create_mcp", "navigate", "computer", "read_page", "find", "form_input",
					"file_upload", "browser_batch")
			.map(tool -> "mcp__claude-in-chrome__" + tool)
			.collect(Collectors.toUnmodifiableSet());

	private final ClaudeCodeProperties properties;

	private final JsonMapper jsonMapper;

	ClaudeCodeRunner(ClaudeCodeProperties properties, JsonMapper jsonMapper) {
		this.properties = properties;
		this.jsonMapper = jsonMapper;
	}

	/** Prepares the working directory of a run. */
	@FunctionalInterface
	interface Workspace {

		Workspace EMPTY = directory -> { };

		void fill(Path directory) throws IOException;

	}

	/**
	 * Runs Claude Code in a temporary directory.
	 * @param systemPrompt a single line without quotes
	 * @param schema JSON schema of the result
	 * @param tools names of the only tools the model may use
	 * @return JSON that Claude Code has checked against the schema
	 * @throws AiException when there is no such result
	 */
	JsonNode run(String systemPrompt, String prompt, String schema, Set<String> tools, Workspace workspace) {
		return run(systemPrompt, directory -> prompt, schema, tools, workspace, false);
	}

	/**
	 * Runs Claude Code with access to Chrome on this computer. That works only with the login of the system user, not
	 * with a token.
	 * @param prompt made for the working directory
	 * @see #run(String, String, String, Set, Workspace)
	 */
	JsonNode runInBrowser(String systemPrompt, Function<Path, String> prompt, String schema, Workspace workspace) {
		// Browser tools are loaded on demand, and reading a file is what allows uploading it.
		return run(systemPrompt, prompt, schema, Set.of("Read", "ToolSearch"), workspace, true);
	}

	private JsonNode run(String systemPrompt, Function<Path, String> prompt, String schema, Set<String> tools,
			Workspace workspace, boolean browser) {
		Path root = null;
		try {
			root = Files.createTempDirectory("clutter-ai-");
			Path workingDirectory = Files.createDirectory(root.resolve("work"));
			workspace.fill(workingDirectory);
			return execute(command(systemPrompt, schema, tools, browser), prompt.apply(workingDirectory), root,
					workingDirectory, browser);
		}
		catch (IOException e) {
			throw new AiException(FailureReason.UNAVAILABLE, "Cannot run Claude Code: " + e.getMessage(), e);
		}
		finally {
			deleteQuietly(root);
		}
	}

	private List<String> command(String systemPrompt, String schema, Set<String> tools, boolean browser) {
		String toolList = String.join(",", new TreeSet<>(tools));
		Set<String> allowed = new TreeSet<>(tools);
		if (browser) {
			allowed.addAll(BROWSER_TOOLS);
		}
		List<String> command = new ArrayList<>(properties.command());
		command.addAll(List.of("-p",
				"--output-format", "json",
				"--model", properties.model(),
				"--max-turns", String.valueOf(browser ? properties.browser().maxTurns() : properties.maxTurns()),
				"--restricted",
				"--strict-mcp-config",
				"--disable-slash-commands",
				"--no-session-persistence",
				"--tools", toolList,
				browser ? "--chrome" : "--no-chrome",
				"--allowedTools", String.join(",", allowed),
				"--permission-mode", "dontAsk",
				"--permission-prompts", "none",
				"--system-prompt", systemPrompt,
				"--json-schema", quoteForWindows(compact(schema))));
		return command;
	}

	private String compact(String schema) {
		return jsonMapper.readTree(schema).toString();
	}

	/** Java passes arguments to Windows programs without escaping the quotes inside them. */
	private static String quoteForWindows(String argument) {
		boolean windows = System.getProperty("os.name").toLowerCase(Locale.ROOT).startsWith("windows");
		return windows ? argument.replace("\"", "\\\"") : argument;
	}

	private JsonNode execute(List<String> command, String prompt, Path root, Path workingDirectory, boolean browser)
			throws IOException {
		Duration timeout = browser ? properties.browser().timeout() : properties.timeout();
		// Files instead of pipes: nothing has to read them while the process runs, so it can never block on a full one.
		Path input = Files.writeString(root.resolve("input"), prompt);
		Path output = root.resolve("output");
		Path errors = root.resolve("errors");
		ProcessBuilder builder = new ProcessBuilder(command)
				.directory(workingDirectory.toFile())
				.redirectInput(input.toFile())
				.redirectOutput(output.toFile())
				.redirectError(errors.toFile());
		prepareEnvironment(builder.environment(), browser);

		Process process = builder.start();
		try {
			if (!waitFor(process, timeout)) {
				throw new AiException(FailureReason.TIMEOUT, "No answer within " + timeout);
			}
		}
		catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			throw new AiException(FailureReason.UNAVAILABLE, "Interrupted while waiting for the answer", e);
		}
		finally {
			kill(process);
		}
		return parse(process.exitValue(), read(output), read(errors));
	}

	private static boolean waitFor(Process process, Duration timeout) throws InterruptedException {
		long end = System.nanoTime() + timeout.toNanos();
		while (true) {
			KeepAwake.touch();
			long left = end - System.nanoTime();
			if (process.waitFor(Math.min(left, KEEP_AWAKE_INTERVAL.toNanos()), TimeUnit.NANOSECONDS)) {
				return true;
			}
			if (left <= KEEP_AWAKE_INTERVAL.toNanos()) {
				return false;
			}
		}
	}

	private void prepareEnvironment(Map<String, String> environment, boolean browser) {
		environment.keySet().removeIf(name -> !PASSED_ENVIRONMENT.contains(name));
		if (!browser && StringUtils.hasText(properties.oauthToken())) {
			environment.put("CLAUDE_CODE_OAUTH_TOKEN", properties.oauthToken().strip());
		}
		environment.put("DISABLE_AUTOUPDATER", "1");
	}

	private static void kill(Process process) {
		if (!process.isAlive()) {
			return;
		}
		process.descendants().forEach(ProcessHandle::destroyForcibly);
		process.destroyForcibly();
		// Its files cannot be deleted on Windows before it is really gone.
		process.onExit().orTimeout(5, TimeUnit.SECONDS).exceptionally(e -> null).join();
	}

	private JsonNode parse(int exitCode, String output, String errors) {
		JsonNode result;
		try {
			result = jsonMapper.readTree(output);
		}
		catch (JacksonException e) {
			result = null;
		}
		if (result == null || !result.isObject()) {
			throw new AiException(FailureReason.UNAVAILABLE, "Claude Code exited with code " + exitCode
					+ " and without a result: " + abbreviate(errors.isBlank() ? output : errors));
		}
		String message = abbreviate(result.path("result").asString(""));
		if (isRateLimited(result, message)) {
			throw new AiException(FailureReason.RATE_LIMITED, message);
		}
		String subtype = result.path("subtype").asString("");
		if (subtype.startsWith("error_max_")) {
			// Out of turns, or no answer that matches the schema after several attempts.
			throw new AiException(FailureReason.INVALID_OUTPUT, "Claude Code gave up: " + subtype);
		}
		if (result.path("is_error").asBoolean(false)) {
			throw new AiException(FailureReason.UNAVAILABLE, "Claude Code reported an error: " + message);
		}
		JsonNode structuredOutput = result.path("structured_output");
		if (!structuredOutput.isObject()) {
			throw new AiException(FailureReason.INVALID_OUTPUT, "No structured output, only: " + message);
		}
		log.info("Claude Code finished in {} ms and {} turns", result.path("duration_ms").asLong(0),
				result.path("num_turns").asInt(0));
		return structuredOutput;
	}

	private static boolean isRateLimited(JsonNode result, String message) {
		return result.path("is_error").asBoolean(false)
				&& (result.path("api_error_status").asInt(0) == HTTP_TOO_MANY_REQUESTS
						// "You've hit your session limit", "... weekly limit", "... Opus limit"
						|| message.matches("(?is).*hit your .*limit.*"));
	}

	private static String read(Path file) throws IOException {
		return new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
	}

	private static String abbreviate(String text) {
		return StringUtils.truncate(text.strip(), 500);
	}

	private static void deleteQuietly(Path directory) {
		try {
			FileSystemUtils.deleteRecursively(directory);
		}
		catch (IOException e) {
			log.warn("Cannot delete temporary directory {}", directory, e);
		}
	}

	private static Set<String> caseInsensitive(String... names) {
		Set<String> set = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
		set.addAll(List.of(names));
		return set;
	}

}
