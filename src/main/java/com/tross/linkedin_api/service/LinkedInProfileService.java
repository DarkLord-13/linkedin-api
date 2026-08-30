package com.tross.linkedin_api.service;

import com.tross.linkedin_api.client.LinkedInProfileClient;
import com.tross.linkedin_api.dto.LinkedInProfileResponse;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

@Service
public class LinkedInProfileService {

	private final LinkedInProfileClient client;

	public LinkedInProfileService(LinkedInProfileClient client) {
		this.client = client;
	}

	public LinkedInProfileResponse getProfile(String profileId) {
		if (!StringUtils.hasText(profileId)) {
			throw new IllegalArgumentException("profileId is required");
		}
		String normalized = profileId.trim();
		return client.fetchProfile(normalized);
	}
}

