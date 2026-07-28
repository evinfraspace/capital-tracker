package com.evinfraspace.CapitalTracker.web;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;

import org.springframework.stereotype.Component;

/**
 * Converts between HTML local date-time and stored UTC {@link Instant} using the app zone.
 */
@Component
public class AppDateTimeSupport {

	private final ZoneId zoneId;

	public AppDateTimeSupport(ZoneId appTimeZone) {
		this.zoneId = appTimeZone;
	}

	public ZoneId zoneId() {
		return zoneId;
	}

	public String zoneDisplayName() {
		return zoneId.getId();
	}

	public Instant toInstant(LocalDateTime localDateTime) {
		if (localDateTime == null) {
			return null;
		}
		return localDateTime.atZone(zoneId).toInstant();
	}

	public LocalDateTime toLocalDateTime(Instant instant) {
		if (instant == null) {
			return null;
		}
		return LocalDateTime.ofInstant(instant, zoneId).withNano(0);
	}

	public LocalDateTime nowLocal() {
		return LocalDateTime.now(zoneId).withNano(0);
	}
}
