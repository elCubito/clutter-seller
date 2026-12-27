package com.clutterseller.ai.claudecode;

import java.time.Duration;
import java.util.List;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * How to run Claude Code.
 * @param command program with leading arguments, normally just {@code claude}
 * @param oauthToken token from {@code claude setup-token}; when empty, the login of the current system user is used
 * @param model alias or full name of the model
 * @param timeout limit for a single run
 * @param maxTurns limit of steps in a single run
 * @param browser limits of a run that operates the browser
 */
@Validated
@ConfigurationProperties("clutter.ai.claude-code")
record ClaudeCodeProperties(@NotEmpty List<String> command, String oauthToken, @NotBlank String model,
		@NotNull Duration timeout, @Positive int maxTurns, @NotNull @Valid Browser browser) {

	record Browser(@NotNull Duration timeout, @Positive int maxTurns) {
	}

	@Override
	public String toString() {
		return "ClaudeCodeProperties[command=" + command + ", oauthToken=***, model=" + model + ", timeout=" + timeout
				+ ", maxTurns=" + maxTurns + ", browser=" + browser + "]";
	}

}
