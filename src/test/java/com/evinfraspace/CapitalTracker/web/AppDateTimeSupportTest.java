package com.evinfraspace.CapitalTracker.web;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.TimeZone;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class AppDateTimeSupportTest {

	private ZoneId previousZone;

	@BeforeEach
	void captureSystemZone() {
		previousZone = ZoneId.systemDefault();
	}

	@AfterEach
	void restoreSystemZone() {
		TimeZone.setDefault(TimeZone.getTimeZone(previousZone));
	}

	@Test
	void helsinkiLocalConvertsToUtcInstant() {
		AppDateTimeSupport support = new AppDateTimeSupport(ZoneId.of("Europe/Helsinki"));
		Instant instant = support.toInstant(LocalDateTime.of(2026, 7, 29, 17, 0));
		assertEquals(Instant.parse("2026-07-29T14:00:00Z"), instant);
	}

	@Test
	void reverseDisplayReturnsSameLocalTime() {
		AppDateTimeSupport support = new AppDateTimeSupport(ZoneId.of("Europe/Helsinki"));
		LocalDateTime local = LocalDateTime.of(2026, 7, 29, 17, 0);
		assertEquals(local, support.toLocalDateTime(support.toInstant(local)));
	}

	@Test
	void changingConfiguredZoneChangesConversion() {
		LocalDateTime local = LocalDateTime.of(2026, 7, 29, 17, 0);
		Instant helsinki = new AppDateTimeSupport(ZoneId.of("Europe/Helsinki")).toInstant(local);
		Instant tokyo = new AppDateTimeSupport(ZoneId.of("Asia/Tokyo")).toInstant(local);
		assertEquals(Instant.parse("2026-07-29T14:00:00Z"), helsinki);
		assertEquals(Instant.parse("2026-07-29T08:00:00Z"), tokyo);
	}

	@Test
	void conversionIndependentOfSystemTimezone() {
		TimeZone.setDefault(TimeZone.getTimeZone("America/New_York"));
		AppDateTimeSupport support = new AppDateTimeSupport(ZoneId.of("Europe/Helsinki"));
		assertEquals(
				Instant.parse("2026-07-29T14:00:00Z"),
				support.toInstant(LocalDateTime.of(2026, 7, 29, 17, 0))
		);
	}
}
