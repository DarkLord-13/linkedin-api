package com.tross.linkedin_api.client;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.tross.linkedin_api.config.LinkedInProperties;
import com.tross.linkedin_api.dto.EducationDto;
import com.tross.linkedin_api.dto.ExperienceDto;
import com.tross.linkedin_api.dto.LinkedInProfileResponse;
import com.tross.linkedin_api.exception.LinkedInClientException;
import com.tross.linkedin_api.exception.LinkedInNotFoundException;
import com.tross.linkedin_api.exception.LinkedInTooManyRequestsException;
import com.tross.linkedin_api.exception.LinkedInUnauthorizedException;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatusCode;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.reactive.function.client.ClientResponse;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.reactive.function.client.WebClientResponseException;

@Component
public class LinkedInProfileClient {

	private static final Logger log = LoggerFactory.getLogger(LinkedInProfileClient.class);
	private static final Pattern TITLE_PATTERN = Pattern.compile("<title>(.*?)</title>", Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
	private static final Pattern META_IMAGE_PRELOAD_PATTERN = Pattern.compile("<link[^>]*rel=\"preload\"[^>]*as=\"image\"[^>]*imageSrcSet=\"(.*?)\"", Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
	private static final Pattern PROFILE_NAME_PATTERN = Pattern.compile("<h2[^>]*>\\s*([^<]+?)\\s*</h2>", Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
	private static final Pattern HEADLINE_PATTERN = Pattern.compile("<p[^>]*>\\s*([^<]*SWE[^<]*|[^<]*Spring Boot[^<]*|[^<]*Software Developer[^<]*)\\s*</p>", Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
	private static final Pattern LOCATION_PATTERN = Pattern.compile("([A-Z][a-zA-Z .,'-]+, [A-Z][a-zA-Z .,'-]+, [A-Z][a-zA-Z .,'-]+)", Pattern.CASE_INSENSITIVE);
	private static final Pattern CURRENT_INFO_PATTERN = Pattern.compile("<p[^>]*>\\s*([^<]+ · [^<]+)\\s*</p>", Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
	private static final Pattern CONNECTIONS_PATTERN = Pattern.compile("(\\d+\\+ connections)", Pattern.CASE_INSENSITIVE);

	private final WebClient webClient;
	private final LinkedInProperties properties;

	public LinkedInProfileClient(WebClient linkedInWebClient, LinkedInProperties properties) {
		this.webClient = linkedInWebClient;
		this.properties = properties;
	}

	public LinkedInProfileResponse fetchProfile(String profileId) {
		if (!StringUtils.hasText(properties.authCookie())) {
			throw new LinkedInClientException("Missing LinkedIn auth cookie");
		}
		if (!StringUtils.hasText(properties.csrfToken())) {
			throw new LinkedInClientException("Missing LinkedIn CSRF token");
		}

		String targetPath = properties.profileEndpoint().replace("{profileId}", profileId);
		log.info("Fetching LinkedIn profile page: {}{}", properties.baseUrl(), targetPath);

		try {
			String html = webClient.get()
				.uri(targetPath)
				.header(HttpHeaders.COOKIE, properties.authCookie())
				.header("csrf-token", properties.csrfToken())
				.header("x-restli-protocol-version", "2.0.0")
				.exchangeToMono(this::handleResponse)
				.block();

			if (!StringUtils.hasText(html)) {
				log.warn("LinkedIn response was empty for profileId={}", profileId);
				throw new LinkedInClientException("Empty LinkedIn response");
			}

			log.info("LinkedIn response received for profileId={} length={}", profileId, html.length());
			logSampleMarkers(html, profileId);
			LinkedInProfileResponse response = parseProfile(html, profileId);
			log.info("Parsed LinkedIn profile profileId={} name={} headline={} location={}", profileId, response.fullName(), response.headline(), response.location());
			return response;
		}
		catch (WebClientResponseException ex) {
			log.warn("LinkedIn upstream error profileId={} status={} bodySnippet={}", profileId, ex.getStatusCode().value(), snippet(ex.getResponseBodyAsString()));
			HttpStatusCode status = ex.getStatusCode();
			if (status.value() == 401 || status.value() == 403) {
				throw new LinkedInUnauthorizedException("LinkedIn auth failed");
			}
			if (status.value() == 404) {
				throw new LinkedInNotFoundException("LinkedIn profile not found");
			}
			if (status.value() == 429) {
				throw new LinkedInTooManyRequestsException("LinkedIn rate limit reached");
			}
			throw new LinkedInClientException("LinkedIn request failed", ex);
		}
		catch (RuntimeException ex) {
			if (ex instanceof LinkedInUnauthorizedException || ex instanceof LinkedInNotFoundException || ex instanceof LinkedInTooManyRequestsException) {
				throw ex;
			}
			log.warn("LinkedIn fetch failed profileId={} error={}", profileId, ex.getMessage(), ex);
			throw new LinkedInClientException("LinkedIn request failed", ex);
		}
	}

	private reactor.core.publisher.Mono<String> handleResponse(ClientResponse response) {
		log.info("LinkedIn upstream response status={} contentType={} contentEncoding={} headers={}",
			response.statusCode().value(),
			response.headers().contentType().orElse(null),
			response.headers().header(HttpHeaders.CONTENT_ENCODING),
			response.headers().asHttpHeaders());

		if (response.statusCode().isError()) {
			return response.createException().flatMap(reactor.core.publisher.Mono::error);
		}

		return response.bodyToMono(String.class)
			.doOnNext(body -> log.info("LinkedIn upstream decoded body length={}", body != null ? body.length() : 0));
	}

	private void logSampleMarkers(String html, String profileId) {
		log.info("LinkedIn HTML markers profileId={} title={} profileName={} headline={} location={} imagePreload={}",
			profileId,
			firstGroupOrDefault(TITLE_PATTERN, html, null),
			firstGroupOrDefault(PROFILE_NAME_PATTERN, html, null),
			firstGroupOrDefault(HEADLINE_PATTERN, html, null),
			firstGroupOrDefault(LOCATION_PATTERN, html, null),
			firstGroupOrDefault(META_IMAGE_PRELOAD_PATTERN, html, null));
		log.info("LinkedIn HTML contains profileId string: {}", html.contains(profileId));
		log.info("LinkedIn HTML contains profile name string: {}", html.contains("Nishant Kumar"));
		log.info("LinkedIn HTML startsWith <!DOCTYPE: {}", html.startsWith("<!DOCTYPE"));
		log.info("LinkedIn HTML startsWith first chars: {}", snippet(html));
	}

	private LinkedInProfileResponse parseProfile(String html, String profileId) {
		String title = firstGroupOrDefault(TITLE_PATTERN, html, null);
		String fullName = firstGroupOrDefault(PROFILE_NAME_PATTERN, html, null);
		String headline = firstGroupOrDefault(HEADLINE_PATTERN, html, null);
		String location = firstGroupOrDefault(LOCATION_PATTERN, html, null);
		String currentInfo = firstGroupOrDefault(CURRENT_INFO_PATTERN, html, null);
		String connections = firstGroupOrDefault(CONNECTIONS_PATTERN, html, null);
		String imageSrcSet = firstGroupOrDefault(META_IMAGE_PRELOAD_PATTERN, html, null);

		if (!StringUtils.hasText(fullName) && StringUtils.hasText(title)) {
			fullName = title.replace(" | LinkedIn", "").trim();
		}

		List<String> profileImages = extractProfileImages(imageSrcSet);
		List<ExperienceDto> experience = StringUtils.hasText(currentInfo)
			? List.of(new ExperienceDto(null, currentInfo.split(" · ")[0], null, null, connections))
			: List.of();
		List<EducationDto> education = StringUtils.hasText(currentInfo) && currentInfo.contains(" · ")
			? List.of(new EducationDto(currentInfo.split(" · ")[1], null, null, null, null))
			: List.of();

		return new LinkedInProfileResponse(
			profileId,
			fullName,
			headline,
			location,
			null,
			experience,
			education,
			List.of(),
			List.of(),
			List.of(),
			profileImages,
			"linkedin-html",
			Instant.now()
		);
	}

	private List<String> extractProfileImages(String imageSrcSet) {
		if (!StringUtils.hasText(imageSrcSet)) {
			return List.of();
		}
		List<String> images = new ArrayList<>();
		for (String entry : imageSrcSet.split(",")) {
			String trimmed = stripHtml(entry).trim();
			if (!trimmed.isBlank()) {
				String[] parts = trimmed.split(" ");
				if (parts.length > 0 && parts[0].startsWith("https://")) {
					images.add(parts[0]);
				}
			}
		}
		return images;
	}

	private String firstGroupOrDefault(Pattern pattern, String input, String fallback) {
		Matcher matcher = pattern.matcher(input);
		if (matcher.find()) {
			String value = matcher.groupCount() >= 1 ? matcher.group(1) : matcher.group();
			return StringUtils.hasText(value) ? stripHtml(value).trim() : fallback;
		}
		return fallback;
	}

	private String stripHtml(String text) {
		return text.replaceAll("<[^>]+>", "").replace("&amp;", "&").replace("&quot;", "\"").replace("&#x27;", "'").replace("&lt;", "<").replace("&gt;", ">");
	}

	private String snippet(String text) {
		if (!StringUtils.hasText(text)) {
			return "";
		}
		String compact = text.replaceAll("\\s+", " ").trim();
		return compact.length() <= 300 ? compact : compact.substring(0, 300);
	}
}
