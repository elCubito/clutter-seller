package com.clutterseller;

import java.time.Clock;
import java.time.Duration;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.context.annotation.Bean;

@SpringBootApplication
@ConfigurationPropertiesScan
public class ClutterSellerApplication {

	public static void main(String[] args) {
		SpringApplication.run(ClutterSellerApplication.class, args);
	}

	/** Ticks in microseconds, the precision of a Postgres timestamp, so a value reads back exactly as written. */
	@Bean
	Clock clock() {
		return Clock.tick(Clock.systemUTC(), Duration.ofNanos(1000));
	}

}
