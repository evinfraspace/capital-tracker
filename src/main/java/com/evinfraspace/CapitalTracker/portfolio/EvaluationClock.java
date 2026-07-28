package com.evinfraspace.CapitalTracker.portfolio;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneOffset;

/**
 * Technical UTC timeline helpers for portfolio valuation.
 */
public final class EvaluationClock {

	private EvaluationClock() {
	}

	/**
	 * Inclusive end of the valuation date in UTC.
	 */
	public static Instant endOfDayUtc(LocalDate date) {
		return date.atTime(LocalTime.MAX).toInstant(ZoneOffset.UTC);
	}
}
