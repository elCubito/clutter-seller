package com.clutterseller.web;

import java.io.IOException;

import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.Resource;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import org.springframework.web.servlet.resource.PathResourceResolver;

/**
 * Serves the Angular build. Paths such as {@code /items/42} exist only in the browser's router, so opening or
 * reloading them has to return {@code index.html}.
 */
@Configuration(proxyBeanMethods = false)
class SinglePageApplicationConfiguration implements WebMvcConfigurer {

	@Override
	public void addResourceHandlers(ResourceHandlerRegistry registry) {
		registry.addResourceHandler("/**")
				.addResourceLocations("classpath:/static/")
				.resourceChain(false)
				.addResolver(new PathResourceResolver() {

					@Override
					protected Resource getResource(String path, Resource location) throws IOException {
						Resource resource = super.getResource(path, location);
						if (resource != null || !isClientRoute(path)) {
							return resource;
						}
						return super.getResource("index.html", location);
					}

				});
	}

	/** An unknown API path or a missing file must stay a 404 instead of turning into an HTML page. */
	private static boolean isClientRoute(String path) {
		return !path.startsWith("api/") && !path.startsWith("actuator/") && !path.contains(".");
	}

}
