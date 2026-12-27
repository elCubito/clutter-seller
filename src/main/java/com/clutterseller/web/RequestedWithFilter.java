package com.clutterseller.web;

import java.io.IOException;
import java.util.Set;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * CSRF protection: requests that change something must carry an {@code X-Requested-With} header.
 *
 * <p>Browsers attach remembered Basic credentials also to requests sent by other sites, and a plain HTML form can
 * send the multipart request that creates an item. A form cannot add a header, though, and a script on another site
 * can do so only with permission from a CORS preflight, which this application never grants.
 */
class RequestedWithFilter extends OncePerRequestFilter {

	static final String HEADER = "X-Requested-With";

	private static final Set<String> SAFE_METHODS = Set.of("GET", "HEAD", "OPTIONS", "TRACE");

	@Override
	protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
			throws ServletException, IOException {
		if (SAFE_METHODS.contains(request.getMethod()) || request.getHeader(HEADER) != null) {
			chain.doFilter(request, response);
		}
		else {
			response.sendError(HttpServletResponse.SC_FORBIDDEN, "Missing " + HEADER + " header");
		}
	}

}
