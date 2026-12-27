package com.clutterseller.item;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.Locale;

/**
 * Marketplaces an item can be listed on.
 */
public enum Marketplace {

	OLX("olx.pl"),
	VINTED("vinted.pl");

	static final int URL_MAX_LENGTH = 2048;

	private final String domain;

	Marketplace(String domain) {
		this.domain = domain;
	}

	public String domain() {
		return domain;
	}

	/**
	 * Checks that a link leads to a page of this marketplace. The link is shown as clickable in the UI, so other
	 * schemes (e.g. {@code javascript:}) and foreign sites must not get through.
	 * @return the link without surrounding whitespace
	 * @throws InvalidListingUrlException when it does not
	 */
	String requireListingUrl(String url) {
		String stripped = url.strip();
		if (stripped.length() > URL_MAX_LENGTH || !isPageOfThisMarketplace(stripped)) {
			throw new InvalidListingUrlException(this);
		}
		return stripped;
	}

	private boolean isPageOfThisMarketplace(String url) {
		URI uri;
		try {
			uri = new URI(url);
		}
		catch (URISyntaxException e) {
			return false;
		}
		if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.getHost() == null) {
			return false;
		}
		String host = uri.getHost().toLowerCase(Locale.ROOT);
		boolean ownHost = host.equals(domain) || host.endsWith("." + domain);
		boolean plainAuthority = uri.getUserInfo() == null && uri.getPort() == -1;
		// The home page is the likely mistake when the link is taken from the active browser tab.
		boolean homePage = uri.getPath().isEmpty() || uri.getPath().equals("/");
		return ownHost && plainAuthority && !homePage;
	}

}
