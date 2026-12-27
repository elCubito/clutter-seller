package com.clutterseller.web;

import static org.springframework.security.config.Customizer.withDefaults;

import jakarta.servlet.DispatcherType;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.provisioning.InMemoryUserDetailsManager;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.www.BasicAuthenticationFilter;

/**
 * HTTP Basic for the whole UI and API, for a single user.
 */
@Configuration(proxyBeanMethods = false)
class SecurityConfiguration {

	// Browsers load these without credentials, and they reveal nothing.
	private static final String[] PUBLIC_PATHS = {
			"/actuator/health", "/manifest.webmanifest", "/favicon.ico", "/icons/*" };

	@Bean
	SecurityFilterChain securityFilterChain(HttpSecurity http) {
		return http
				.authorizeHttpRequests(requests -> requests
						// Rendering an error is not a new request. Denying it would turn every error sent by a
						// filter into a 401, which looks like a wrong password.
						.dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
						.requestMatchers(PUBLIC_PATHS).permitAll()
						.anyRequest().authenticated())
				.httpBasic(withDefaults())
				.sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
				// Replaced by RequestedWithFilter, which also suits the browser extension.
				.csrf(AbstractHttpConfigurer::disable)
				.addFilterBefore(new RequestedWithFilter(), BasicAuthenticationFilter.class)
				.build();
	}

	@Bean
	UserDetailsService userDetailsService(SecurityProperties properties) {
		// Deliberately not hashed: the password comes in plain text from the environment anyway, while hashing it
		// on every stateless request (each thumbnail is one) would take most of the time on the NAS.
		return new InMemoryUserDetailsManager(User.withUsername(properties.username())
				.password("{noop}" + properties.password())
				.roles("USER")
				.build());
	}

}
