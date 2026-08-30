package com.tross.linkedin_api.client;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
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
	private static final Pattern PROFILE_NAME_PATTERN = Pattern.compile("<h2[^>]*>([^<]+)</h2>", Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
	private static final Pattern HEADLINE_HTML_PATTERN = Pattern.compile("<p[^>]*>\\s*([^<]*(?:SWE|Spring Boot|Software Developer)[^<]*)\\s*</p>", Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
	private static final Pattern LOCATION_PATTERN = Pattern.compile("([A-Z][a-zA-Z .,'-]+, [A-Z][a-zA-Z .,'-]+, [A-Z][a-zA-Z .,'-]+)");
	private static final Pattern CURRENT_INFO_PATTERN = Pattern.compile("<p[^>]*>\\s*([^<]+ · [^<]+)\\s*</p>", Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
	private static final Pattern CURRENT_INFO_FALLBACK_PATTERN = Pattern.compile("<p[^>]*>\\s*([^<]*(?:UBS|Vellore Institute of Technology)[^<]*)\\s*</p>", Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
	private static final Pattern CONNECTIONS_PATTERN = Pattern.compile("(\\d+\\+ connections)", Pattern.CASE_INSENSITIVE);
	private static final Pattern FULL_NAME_FALLBACK_PATTERN = Pattern.compile("<h1[^>]*>([^<]+)</h1>", Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
	private static final String TOP_CARD_START = "profile.card.ref";
	private static final String TOP_CARD_END = "profileCardsExperienceOnly";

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
			logDebugSections(html);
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
			firstGroupOrDefault(PROFILE_NAME_PATTERN, extractTopCard(html), null),
			firstGroupOrDefault(HEADLINE_HTML_PATTERN, extractTopCard(html), null),
			firstGroupOrDefault(LOCATION_PATTERN, extractTopCard(html), null),
			firstGroupOrDefault(META_IMAGE_PRELOAD_PATTERN, extractTopCard(html), firstGroupOrDefault(META_IMAGE_PRELOAD_PATTERN, html, null)));
		log.info("LinkedIn HTML contains profileId string: {}", html.contains(profileId));
		log.info("LinkedIn HTML contains profile name string: {}", html.contains("Nishant Kumar"));
		log.info("LinkedIn HTML startsWith <!DOCTYPE: {}", html.startsWith("<!DOCTYPE"));
		log.info("LinkedIn HTML startsWith first chars: {}", snippet(html));
	}

	private void logDebugSections(String html) {
		logSection(html, "Nishant Kumar");
		logSection(html, "About");
		logSection(html, "Experience");
		logSection(html, "Education");
		logSection(html, "Skills");
		logSection(html, "Licenses & certifications");
		logSection(html, "Languages");
		logSection(html, "500+ connections");
	}

	private void logSection(String html, String marker) {
		int index = html.indexOf(marker);
		if (index < 0) {
			log.info("LinkedIn debug section marker not found: {}", marker);
			return;
		}
		int start = Math.max(0, index - 400);
		int end = Math.min(html.length(), index + 1600);
		String section = html.substring(start, end).replaceAll("\\s+", " ").trim();
		log.info("LinkedIn debug section [{}]: {}", marker, section);
	}

	private LinkedInProfileResponse parseProfile(String html, String profileId) {
		String topCard = extractTopCard(html);
		String title = firstGroupOrDefault(TITLE_PATTERN, html, null);
		String topCardText = normalizeWhitespace(stripHtml(topCard));

		String fullName = sanitizeName(firstGroupOrDefault(PROFILE_NAME_PATTERN, topCard, null), title);
		if (!StringUtils.hasText(fullName)) {
			fullName = sanitizeName(firstGroupOrDefault(FULL_NAME_FALLBACK_PATTERN, topCard, null), title);
		}
		if (!StringUtils.hasText(fullName)) {
			fullName = sanitizeName(title != null ? title.replace(" | LinkedIn", "").trim() : null, title);
		}

		String headline = firstGroupOrDefault(HEADLINE_HTML_PATTERN, topCard, null);
		if (!StringUtils.hasText(headline)) {
			headline = extractHeadline(topCardText, fullName);
		}
		if (StringUtils.hasText(headline)) {
			headline = headline.replaceAll("\\b[A-Z][a-zA-Z .,'-]+, [A-Z][a-zA-Z .,'-]+, [A-Z][a-zA-Z .,'-]+\\b", " ");
			headline = normalizeWhitespace(headline);
		}

		String location = extractLocation(topCardText);
		String cleanedTopCardText = removeExtractedLocation(topCardText, location);
		String currentInfo = firstGroupOrDefault(CURRENT_INFO_PATTERN, topCard, null);
		if (!StringUtils.hasText(currentInfo)) {
			currentInfo = firstGroupOrDefault(CURRENT_INFO_FALLBACK_PATTERN, topCard, null);
		}
		if (!StringUtils.hasText(currentInfo)) {
			currentInfo = extractCurrentInfo(cleanedTopCardText);
		}
		String connections = extractConnections(cleanedTopCardText);
		String imageSrcSet = firstGroupOrDefault(META_IMAGE_PRELOAD_PATTERN, topCard, firstGroupOrDefault(META_IMAGE_PRELOAD_PATTERN, html, null));

		List<String> profileImages = extractProfileImages(imageSrcSet);
		List<ExperienceDto> experience = buildExperience(currentInfo, connections);
		List<EducationDto> education = buildEducation(currentInfo);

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

	private String extractTopCard(String html) {
		int start = html.indexOf(TOP_CARD_START);
		if (start < 0) {
			return html;
		}
		int sectionStart = html.lastIndexOf("<section", start);
		if (sectionStart < 0) {
			sectionStart = start;
		}
		int end = html.indexOf(TOP_CARD_END, start);
		if (end < 0) {
			end = Math.min(html.length(), start + 20000);
		}
		return html.substring(sectionStart, end);
	}

	private String extractHeadline(String topCardText, String fullName) {
		if (!StringUtils.hasText(topCardText)) {
			return null;
		}
		String cleaned = topCardText;
		if (StringUtils.hasText(fullName)) {
			cleaned = cleaned.replace(fullName, " ");
		}
		Matcher matcher = Pattern.compile("(SWE[^·]+|[^·]*Spring Boot[^·]+|[^·]*Software Developer[^·]+)", Pattern.CASE_INSENSITIVE).matcher(cleaned);
		if (matcher.find()) {
			return normalizeWhitespace(matcher.group(1));
		}
		return null;
	}

	private String extractLocation(String topCardText) {
		if (!StringUtils.hasText(topCardText)) {
			return null;
		}
		Matcher matcher = LOCATION_PATTERN.matcher(topCardText);
		while (matcher.find()) {
			String candidate = normalizeWhitespace(matcher.group(1));
			if (!StringUtils.hasText(candidate)) {
				continue;
			}
			String lower = candidate.toLowerCase();
			if (!lower.contains("spring boot") && !lower.contains("software developer") && !lower.contains("notifications")) {
				return candidate;
			}
		}
		return null;
	}

	private String removeExtractedLocation(String topCardText, String location) {
		if (!StringUtils.hasText(topCardText) || !StringUtils.hasText(location)) {
			return topCardText;
		}
		return normalizeWhitespace(topCardText.replace(location, " "));
	}

	private String extractCurrentInfo(String cleanedTopCardText) {
		if (!StringUtils.hasText(cleanedTopCardText)) {
			return null;
		}
		Matcher matcher = Pattern.compile("([A-Za-z0-9&.,'()\\- ]+ · [A-Za-z0-9&.,'()\\- ]+)").matcher(cleanedTopCardText);
		while (matcher.find()) {
			String candidate = normalizeWhitespace(matcher.group(1));
			if (StringUtils.hasText(candidate)
				&& !candidate.toLowerCase().contains("connections")
				&& !candidate.toLowerCase().contains("contact info")
				&& !candidate.toLowerCase().contains("open to")
				&& !candidate.toLowerCase().contains("bengaluru, karnataka, india")) {
				return candidate;
			}
		}
		return null;
	}

	private String extractConnections(String topCardText) {
		Matcher matcher = CONNECTIONS_PATTERN.matcher(topCardText);
		return matcher.find() ? matcher.group(1) : null;
	}

	private String sanitizeName(String fullName, String title) {
		if (!StringUtils.hasText(fullName) && StringUtils.hasText(title)) {
			fullName = title.replace(" | LinkedIn", "").trim();
		}
		if (StringUtils.hasText(fullName)) {
			String normalized = normalizeWhitespace(fullName);
			if (!StringUtils.hasText(normalized)) {
				return null;
			}
			if (normalized.contains("notifications") || normalized.equalsIgnoreCase("Me") || normalized.toLowerCase().contains("linkedin profile")) {
				return StringUtils.hasText(title) ? title.replace(" | LinkedIn", "").trim() : null;
			}
			return normalized;
		}
		return null;
	}

	private List<ExperienceDto> buildExperience(String currentInfo, String connections) {
		if (!StringUtils.hasText(currentInfo)) {
			return List.of();
		}
		if (currentInfo.contains(" · ")) {
			String[] parts = currentInfo.split(" · ", 2);
			return List.of(new ExperienceDto(null, normalizeWhitespace(parts[0]), null, null, connections));
		}
		return List.of(new ExperienceDto(null, normalizeWhitespace(currentInfo), null, null, connections));
	}

	private List<EducationDto> buildEducation(String currentInfo) {
		if (!StringUtils.hasText(currentInfo) || !currentInfo.contains(" · ")) {
			return List.of();
		}
		String[] parts = currentInfo.split(" · ", 2);
		return List.of(new EducationDto(normalizeWhitespace(parts[1]), null, null, null, null));
	}

	private List<String> extractProfileImages(String imageSrcSet) {
		if (!StringUtils.hasText(imageSrcSet)) {
			return List.of();
		}
		Set<String> images = new LinkedHashSet<>();
		for (String entry : imageSrcSet.split(",")) {
			String trimmed = stripHtml(entry).trim();
			if (!trimmed.isBlank()) {
				String[] parts = trimmed.split(" ");
				if (parts.length > 0 && parts[0].startsWith("https://")) {
					images.add(parts[0]);
				}
			}
		}
		return new ArrayList<>(images);
	}

	private String firstGroupOrDefault(Pattern pattern, String input, String fallback) {
		Matcher matcher = pattern.matcher(input);
		if (matcher.find()) {
			String value = matcher.groupCount() >= 1 ? matcher.group(1) : matcher.group();
			return StringUtils.hasText(value) ? normalizeWhitespace(stripHtml(value)) : fallback;
		}
		return fallback;
	}

	private String stripHtml(String text) {
		return text.replaceAll("<[^>]+>", " ")
			.replace("&amp;", "&")
			.replace("&quot;", "\"")
			.replace("&#x27;", "'")
			.replace("&lt;", "<")
			.replace("&gt;", ">");
	}

	private String normalizeWhitespace(String text) {
		return StringUtils.hasText(text) ? text.replaceAll("\\s+", " ").trim() : null;
	}

	private String snippet(String text) {
		String compact = normalizeWhitespace(text);
		if (!StringUtils.hasText(compact)) {
			return "";
		}
		return compact.length() <= 300 ? compact : compact.substring(0, 300);
	}
}
