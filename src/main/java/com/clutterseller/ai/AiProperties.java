package com.clutterseller.ai;

import java.time.Duration;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Settings of the queue, independent of the AI in use.
 * @param enabled false leaves new items waiting, e.g. in tests or without a subscription
 * @param pollInterval how often to look for new items
 * @param rateLimitRetryDelay how long after hitting a usage limit to try again
 * @param maxPhotos how many photos of an item to show to AI, starting with the main one
 */
@Validated
@ConfigurationProperties("clutter.ai")
record AiProperties(boolean enabled, @NotNull Duration pollInterval, @NotNull Duration rateLimitRetryDelay,
		@Positive int maxPhotos) {
}
