package com.evinfraspace.CapitalTracker.portfolio;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Collections;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import com.evinfraspace.CapitalTracker.common.CurrencyCode;

/**
 * Neutral opening portfolio state used by calculators. Loaded by application services from
 * {@code AccountOpeningSnapshot}; calculators never load repositories themselves.
 *
 * <p>When {@link #isPresent()} is false, cash and positions start at zero (legacy accounts).
 */
public record OpeningPortfolioState(
		Instant effectiveAt,
		Map<CurrencyCode, BigDecimal> cashByCurrency,
		Map<UUID, OpeningPositionState> positions
) {

	public OpeningPortfolioState {
		cashByCurrency = cashByCurrency == null || cashByCurrency.isEmpty()
				? Map.of()
				: Collections.unmodifiableMap(new EnumMap<>(cashByCurrency));
		positions = positions == null || positions.isEmpty()
				? Map.of()
				: Collections.unmodifiableMap(new LinkedHashMap<>(positions));
		if (effectiveAt != null) {
			Objects.requireNonNull(cashByCurrency);
			Objects.requireNonNull(positions);
		}
	}

	public static OpeningPortfolioState empty() {
		return new OpeningPortfolioState(null, Map.of(), Map.of());
	}

	public boolean isPresent() {
		return effectiveAt != null;
	}

	public boolean isEmpty() {
		return !isPresent();
	}
}
