package com.tross.linkedin_api.dto;

import java.time.Instant;
import java.util.List;

public record LinkedInProfileResponse(
	String profileId,
	String fullName,
	String headline,
	String location,
	String about,
	List<ExperienceDto> experience,
	List<EducationDto> education,
	List<String> skills,
	List<String> certifications,
	List<String> languages,
	List<String> profileImages,
	String source,
	Instant fetchedAt
) {
}

