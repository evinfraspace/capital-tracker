package com.evinfraspace.CapitalTracker.tinvest.infrastructure;

import java.time.Instant;

import com.google.protobuf.Timestamp;

/**
 * Converts CapitalTracker half-open {@code [fromInclusive, toExclusive)} into T-Invest
 * inclusive {@code [from, to]} bounds for {@code GetOperationsByCursor}.
 * <p>
 * Application semantics: operations with {@code occurredAt} in {@code [fromInclusive, toExclusive)}.
 * T-Invest API treats {@code to} as inclusive, so the gateway sends
 * {@code toInclusive = toExclusive - 1 nanosecond} (when {@code toExclusive} is after epoch).
 * <p>
 * This mapper is the single place for the conversion — callers must not apply it twice.
 */
final class TInvestOperationsPeriodMapper {

	private TInvestOperationsPeriodMapper() {
	}

	static Instant toInclusiveUpperBound(Instant toExclusive) {
		if (toExclusive == null) {
			return null;
		}
		if (toExclusive.getEpochSecond() > 0 || toExclusive.getNano() > 0) {
			return toExclusive.minusNanos(1);
		}
		return toExclusive;
	}

	static Timestamp toTimestamp(Instant instant) {
		if (instant == null) {
			return null;
		}
		return Timestamp.newBuilder()
				.setSeconds(instant.getEpochSecond())
				.setNanos(instant.getNano())
				.build();
	}

	static Instant fromTimestamp(Timestamp timestamp) {
		if (timestamp == null) {
			return null;
		}
		return Instant.ofEpochSecond(timestamp.getSeconds(), timestamp.getNanos());
	}
}
