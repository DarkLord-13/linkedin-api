package com.tross.linkedin_api.controller;

import com.tross.linkedin_api.dto.LinkedInProfileResponse;
import com.tross.linkedin_api.service.LinkedInProfileService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/profiles")
public class LinkedInProfileController {

	private final LinkedInProfileService service;

	@GetMapping("/{profileId}")
	public ResponseEntity<LinkedInProfileResponse> getProfile(@PathVariable String profileId) {
		return ResponseEntity.ok(service.getProfile(profileId));
	}
}

