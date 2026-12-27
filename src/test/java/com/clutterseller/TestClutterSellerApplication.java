package com.clutterseller;

import org.springframework.boot.SpringApplication;

/**
 * Runs the application with a throwaway database; used by the Playwright end-to-end tests
 * ({@code ./mvnw spring-boot:test-run}).
 */
public class TestClutterSellerApplication {

	public static void main(String[] args) {
		SpringApplication.from(ClutterSellerApplication::main).with(TestcontainersConfiguration.class).run(args);
	}

}
