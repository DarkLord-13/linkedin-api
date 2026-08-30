package com.tross.linkedin_api.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "linkedin")
public record LinkedInProperties(
	String baseUrl,
	String profileEndpoint,
	String authCookie,
	String csrfToken,
	String userAgent,
	int timeoutMs
) {
}

