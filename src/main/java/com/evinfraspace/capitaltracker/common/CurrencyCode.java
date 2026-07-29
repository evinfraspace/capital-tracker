package com.evinfraspace.CapitalTracker.common;

import java.util.Arrays;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Supported ISO-4217 currency codes for MVP.
 *
 * <p>Account {@code baseCurrency} is a reporting currency, not a hard constraint on operations.
 * Cash and valuation are tracked per currency until FX conversion is available.
 */
public enum CurrencyCode {
	RUB,
	USD,
	EUR,
	CNY,
	GBP;

	private static final Set<String> CODES = Arrays.stream(values())
			.map(Enum::name)
			.collect(Collectors.toUnmodifiableSet());

	public static CurrencyCode parse(String raw) {
		if (raw == null || raw.isBlank()) {
			throw new IllegalArgumentException("Currency is required");
		}
		String normalized = raw.trim().toUpperCase(Locale.ROOT);
		if (!CODES.contains(normalized)) {
			throw new IllegalArgumentException("Unsupported currency: " + raw);
		}
		return CurrencyCode.valueOf(normalized);
	}

	public static boolean isSupported(String raw) {
		if (raw == null || raw.isBlank()) {
			return false;
		}
		return CODES.contains(raw.trim().toUpperCase(Locale.ROOT));
	}
}
