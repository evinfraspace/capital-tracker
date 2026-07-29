package com.evinfraspace.CapitalTracker.tinvest.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;

import org.junit.jupiter.api.Test;

import com.google.protobuf.Timestamp;

class TInvestOperationsPeriodMapperTest {

	@Test
	void fromInclusiveUnchanged() {
		Instant from = Instant.parse("2025-06-01T00:00:00Z");
		Timestamp ts = TInvestOperationsPeriodMapper.toTimestamp(from);
		assertThat(ts.getSeconds()).isEqualTo(from.getEpochSecond());
		assertThat(ts.getNanos()).isEqualTo(from.getNano());
	}

	@Test
	void toExclusiveConvertedToMinusOneNanosecond() {
		Instant toExclusive = Instant.parse("2025-06-02T00:00:00Z");
		Instant toInclusive = TInvestOperationsPeriodMapper.toInclusiveUpperBound(toExclusive);
		assertThat(toInclusive).isEqualTo(toExclusive.minusNanos(1));
	}

	@Test
	void lastNanosecondOfLocalDayIncluded() {
		ZoneId zone = ZoneId.of("Europe/Helsinki");
		LocalDate day = LocalDate.of(2025, 6, 1);
		Instant fromInclusive = day.atStartOfDay(zone).toInstant();
		Instant toExclusive = day.plusDays(1).atStartOfDay(zone).toInstant();
		Instant toInclusive = TInvestOperationsPeriodMapper.toInclusiveUpperBound(toExclusive);
		assertThat(toInclusive).isEqualTo(toExclusive.minusNanos(1));
		assertThat(toInclusive).isAfterOrEqualTo(fromInclusive);
		assertThat(toInclusive).isBefore(toExclusive);
	}

	@Test
	void firstNanosecondOfNextDayNotIncluded() {
		ZoneId zone = ZoneId.of("Europe/Helsinki");
		LocalDate day = LocalDate.of(2025, 6, 1);
		Instant toExclusive = day.plusDays(1).atStartOfDay(zone).toInstant();
		Instant toInclusive = TInvestOperationsPeriodMapper.toInclusiveUpperBound(toExclusive);
		assertThat(toInclusive).isBefore(toExclusive);
		assertThat(toExclusive).isEqualTo(toInclusive.plusNanos(1));
	}

	@Test
	void springDstTransitionEuropeHelsinki() {
		ZoneId zone = ZoneId.of("Europe/Helsinki");
		// 2025-03-30: clocks spring forward 03:00 → 04:00
		LocalDate day = LocalDate.of(2025, 3, 30);
		Instant fromInclusive = day.atStartOfDay(zone).toInstant();
		Instant toExclusive = day.plusDays(1).atStartOfDay(zone).toInstant();
		Instant toInclusive = TInvestOperationsPeriodMapper.toInclusiveUpperBound(toExclusive);
		assertThat(toInclusive).isEqualTo(toExclusive.minusNanos(1));
		ZonedDateTime lastIncluded = toInclusive.atZone(zone);
		assertThat(lastIncluded.toLocalDate()).isEqualTo(day);
		assertThat(fromInclusive.atZone(zone).toLocalDate()).isEqualTo(day);
	}

	@Test
	void autumnDstTransitionEuropeHelsinki() {
		ZoneId zone = ZoneId.of("Europe/Helsinki");
		// 2025-10-26: clocks fall back 04:00 → 03:00
		LocalDate day = LocalDate.of(2025, 10, 26);
		Instant toExclusive = day.plusDays(1).atStartOfDay(zone).toInstant();
		Instant toInclusive = TInvestOperationsPeriodMapper.toInclusiveUpperBound(toExclusive);
		assertThat(toInclusive).isEqualTo(toExclusive.minusNanos(1));
		assertThat(toInclusive.atZone(zone).toLocalDate()).isEqualTo(day);
	}

	@Test
	void conversionNotAppliedTwice() {
		Instant toExclusive = Instant.parse("2025-06-02T00:00:00Z");
		Instant once = TInvestOperationsPeriodMapper.toInclusiveUpperBound(toExclusive);
		Instant twice = TInvestOperationsPeriodMapper.toInclusiveUpperBound(once);
		// Mapper always subtracts 1ns from non-epoch instants; callers must not feed an already-converted bound.
		assertThat(once).isEqualTo(toExclusive.minusNanos(1));
		assertThat(twice).isEqualTo(once.minusNanos(1));
		assertThat(twice).isNotEqualTo(once);
	}

	@Test
	void epochPassthrough() {
		assertThat(TInvestOperationsPeriodMapper.toInclusiveUpperBound(Instant.EPOCH)).isEqualTo(Instant.EPOCH);
	}
}
