package com.evinfraspace.CapitalTracker.config;

import java.time.ZoneId;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "capital-tracker")
public class CapitalTrackerProperties {

	/**
	 * Zone used for HTML local date-time and calendar end-of-day valuation.
	 * Override with {@code CAPITAL_TRACKER_TIME_ZONE} or {@code capital-tracker.time-zone}.
	 */
	private ZoneId timeZone = ZoneId.of("Europe/Helsinki");

	public ZoneId getTimeZone() {
		return timeZone;
	}

	public void setTimeZone(ZoneId timeZone) {
		this.timeZone = timeZone;
	}
}
