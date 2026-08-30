package com.tross.linkedin_api.dto;

public record ExperienceDto(
	String title,
	String company,
	String location,
	String dateRange,
	String description
) {
}

