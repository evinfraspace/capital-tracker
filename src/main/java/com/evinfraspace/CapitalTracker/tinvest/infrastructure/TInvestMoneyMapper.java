package com.evinfraspace.CapitalTracker.tinvest.infrastructure;

import java.math.BigDecimal;
import java.math.RoundingMode;

import com.evinfraspace.CapitalTracker.tinvest.domain.TInvestMoneyAmount;

/**
 * Converts T-Invest {@code units}/{@code nano} money representation to {@link BigDecimal}.
 * Rule: {@code value = units + nano / 1_000_000_000}. Does not use {@code double}.
 */
public final class TInvestMoneyMapper {

	private static final BigDecimal NANOS_PER_UNIT = BigDecimal.valueOf(1_000_000_000L);

	private TInvestMoneyMapper() {
	}

	public static BigDecimal toBigDecimal(long units, int nano) {
		BigDecimal unitsPart = BigDecimal.valueOf(units);
		BigDecimal nanoPart = BigDecimal.valueOf(nano).divide(NANOS_PER_UNIT, 9, RoundingMode.UNNECESSARY);
		return unitsPart.add(nanoPart);
	}

	public static TInvestMoneyAmount toMoneyAmount(long units, int nano, String currency) {
		String normalizedCurrency = blankToNull(currency);
		return new TInvestMoneyAmount(toBigDecimal(units, nano), normalizedCurrency);
	}

	public static TInvestMoneyAmount nullSafe(Long units, Integer nano, String currency) {
		if (units == null && nano == null && (currency == null || currency.isBlank())) {
			return null;
		}
		long u = units == null ? 0L : units;
		int n = nano == null ? 0 : nano;
		return toMoneyAmount(u, n, currency);
	}

	private static String blankToNull(String value) {
		if (value == null || value.isBlank()) {
			return null;
		}
		return value.trim();
	}
}
