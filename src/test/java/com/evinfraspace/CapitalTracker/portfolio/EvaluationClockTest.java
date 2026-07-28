package com.evinfraspace.CapitalTracker.portfolio;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;

import org.junit.jupiter.api.Test;

class EvaluationClockTest {

	@Test
	void convertsHelsinkiLocalDateTimeToExpectedInstant() {
		ZoneId helsinki = ZoneId.of("Europe/Helsinki");
		LocalDateTime local = LocalDateTime.of(2026, 7, 29, 17, 0);
		Instant instant = local.atZone(helsinki).toInstant();
		assertEquals(Instant.parse("2026-07-29T14:00:00Z"), instant);
	}

	@Test
	void roundTripLocalDateTimeIndependentOfSystemZone() {
		ZoneId previous = ZoneId.systemDefault();
		try {
			ZoneId helsinki = ZoneId.of("Europe/Helsinki");
			System.setProperty("user.timezone", "America/Los_Angeles");
			java.util.TimeZone.setDefault(java.util.TimeZone.getTimeZone("America/Los_Angeles"));

			LocalDateTime local = LocalDateTime.of(2026, 7, 29, 17, 0);
			Instant instant = local.atZone(helsinki).toInstant();
			LocalDateTime back = LocalDateTime.ofInstant(instant, helsinki).withNano(0);
			assertEquals(local, back);
			assertEquals(Instant.parse("2026-07-29T14:00:00Z"), instant);
		}
		finally {
			java.util.TimeZone.setDefault(java.util.TimeZone.getTimeZone(previous));
			System.setProperty("user.timezone", previous.getId());
		}
	}

	@Test
	void lateEveningOperationBelongsToSameLocalValuationDate() {
		ZoneId helsinki = ZoneId.of("Europe/Helsinki");
		EvaluationClock clock = new EvaluationClock(helsinki);
		LocalDate date = LocalDate.of(2026, 7, 29);
		Instant asOf = clock.endOfDay(date);
		Instant lateEvening = LocalDateTime.of(2026, 7, 29, 23, 45).atZone(helsinki).toInstant();
		Instant nextMorning = LocalDateTime.of(2026, 7, 30, 0, 15).atZone(helsinki).toInstant();

		assertTrue(!lateEvening.isAfter(asOf));
		assertTrue(nextMorning.isAfter(asOf));
	}

	@Test
	void differentZoneChangesEndOfDayInstant() {
		LocalDate date = LocalDate.of(2026, 7, 29);
		Instant helsinki = EvaluationClock.endOfDay(date, ZoneId.of("Europe/Helsinki"));
		Instant tokyo = EvaluationClock.endOfDay(date, ZoneId.of("Asia/Tokyo"));
		Instant utc = EvaluationClock.endOfDay(date, ZoneOffset.UTC);

		// Tokyo (UTC+9) ends the local day earlier in UTC than Helsinki (UTC+3).
		assertTrue(tokyo.isBefore(helsinki));
		assertTrue(!helsinki.equals(utc));
		assertEquals(
				date.atTime(java.time.LocalTime.MAX).atZone(ZoneId.of("Europe/Helsinki")).toInstant(),
				helsinki
		);
	}

	@Test
	void endOfDayDoesNotDependOnJvmDefaultZone() {
		ZoneId previous = ZoneId.systemDefault();
		try {
			LocalDate date = LocalDate.of(2026, 1, 15);
			ZoneId helsinki = ZoneId.of("Europe/Helsinki");
			java.util.TimeZone.setDefault(java.util.TimeZone.getTimeZone("Pacific/Honolulu"));
			Instant a = EvaluationClock.endOfDay(date, helsinki);
			java.util.TimeZone.setDefault(java.util.TimeZone.getTimeZone("Asia/Tokyo"));
			Instant b = EvaluationClock.endOfDay(date, helsinki);
			assertEquals(a, b);
		}
		finally {
			java.util.TimeZone.setDefault(java.util.TimeZone.getTimeZone(previous));
		}
	}
}
