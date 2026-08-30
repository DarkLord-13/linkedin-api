package com.tross.linkedin_api;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan
public class LinkedinApiApplication {

	public static void main(String[] args) {
		SpringApplication.run(LinkedinApiApplication.class, args);
	}

}
