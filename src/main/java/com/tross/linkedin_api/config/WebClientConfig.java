package com.tross.linkedin_api.config;

import java.time.Duration;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;
import org.springframework.http.client.reactive.ReactorClientHttpConnector;
import org.springframework.http.codec.ClientCodecConfigurer;
import org.springframework.web.reactive.function.client.ExchangeStrategies;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.netty.http.client.HttpClient;

@Configuration
@EnableConfigurationProperties(LinkedInProperties.class)
public class WebClientConfig {

	@Bean
	WebClient linkedInWebClient(LinkedInProperties properties) {
		HttpClient httpClient = HttpClient.create()
			.responseTimeout(Duration.ofMillis(properties.timeoutMs()));

		ExchangeStrategies exchangeStrategies = ExchangeStrategies.builder()
			.codecs(this::configureCodecs)
			.build();

		return WebClient.builder()
			.baseUrl(properties.baseUrl())
			.clientConnector(new ReactorClientHttpConnector(httpClient))
			.exchangeStrategies(exchangeStrategies)
			.defaultHeader(HttpHeaders.ACCEPT, "text/html,application/xhtml+xml,application/xml;q=0.9,image/avif,image/webp,image/apng,*/*;q=0.8,application/signed-exchange;v=b3;q=0.7")
			.defaultHeader(HttpHeaders.ACCEPT_LANGUAGE, "en-US,en;q=0.9,en-IN;q=0.8")
			.defaultHeader("DNT", "1")
			.defaultHeader(HttpHeaders.CACHE_CONTROL, "no-cache")
			.defaultHeader("Upgrade-Insecure-Requests", "1")
			.defaultHeader("sec-ch-prefers-color-scheme", "dark")
			.defaultHeader("sec-ch-ua", "\"Chromium\";v=\"152\", \"Not?A_Brand\";v=\"24\", \"Microsoft Edge\";v=\"152\"")
			.defaultHeader("sec-ch-ua-mobile", "?0")
			.defaultHeader("sec-ch-ua-platform", "\"Windows\"")
			.defaultHeader("sec-fetch-dest", "document")
			.defaultHeader("sec-fetch-mode", "navigate")
			.defaultHeader("sec-fetch-site", "none")
			.defaultHeader("sec-fetch-user", "1")
			.defaultHeader(HttpHeaders.USER_AGENT, properties.userAgent())
			.build();
	}

	private void configureCodecs(ClientCodecConfigurer codecs) {
		codecs.defaultCodecs().maxInMemorySize(2 * 1024 * 1024);
	}
}
