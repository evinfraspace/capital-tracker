package com.evinfraspace.CapitalTracker.config;

import java.time.ZoneId;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
@EnableConfigurationProperties(CapitalTrackerProperties.class)
public class CapitalTrackerConfig {

	@Bean
	ZoneId appTimeZone(CapitalTrackerProperties properties) {
		return properties.getTimeZone();
	}
}
