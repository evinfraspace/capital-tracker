package com.evinfraspace.CapitalTracker.portfolio;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZoneOffset;

import org.springframework.stereotype.Component;

/**
 * Calendar end-of-day helpers for portfolio valuation.
 *
 * <p>Operations and the domain model store {@link Instant} (UTC). Valuation dates are local
 * calendar days in the configured application {@link ZoneId}.
 */
@Component
public class EvaluationClock {

	private final ZoneId zoneId;

	public EvaluationClock(ZoneId appTimeZone) {
		this.zoneId = appTimeZone;
	}

	public ZoneId zoneId() {
		return zoneId;
	}

	/**
	 * Inclusive end of the valuation date in the configured zone.
	 */
	public Instant endOfDay(LocalDate date) {
		return endOfDay(date, zoneId);
	}

	/**
	 * Inclusive end of the valuation date in the given zone.
	 */
	public static Instant endOfDay(LocalDate date, ZoneId zone) {
		return date.atTime(LocalTime.MAX).atZone(zone).toInstant();
	}

	/**
	 * @deprecated Prefer {@link #endOfDay(LocalDate)} with the configured zone.
	 * Kept for callers that intentionally need UTC end-of-day.
	 */
	@Deprecated
	public static Instant endOfDayUtc(LocalDate date) {
		return date.atTime(LocalTime.MAX).toInstant(ZoneOffset.UTC);
	}
}
