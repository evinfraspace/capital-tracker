package com.evinfraspace.CapitalTracker.common.error;

import java.util.Collection;
import java.util.Comparator;
import java.util.List;

import org.springframework.http.HttpStatus;

import com.evinfraspace.CapitalTracker.common.CurrencyCode;

/**
 * Aggregate portfolio metrics cannot be computed without FX conversion for the listed currencies.
 */
public class FxConversionRequiredException extends DomainException {

	private final List<CurrencyCode> currencies;

	public FxConversionRequiredException(Collection<CurrencyCode> currencies) {
		super(
				"FX_CONVERSION_REQUIRED",
				"FX conversion required for currencies: " + sorted(currencies),
				HttpStatus.CONFLICT.value()
		);
		this.currencies = sorted(currencies);
	}

	public List<CurrencyCode> getCurrencies() {
		return currencies;
	}

	private static List<CurrencyCode> sorted(Collection<CurrencyCode> currencies) {
		if (currencies == null || currencies.isEmpty()) {
			return List.of();
		}
		return currencies.stream()
				.distinct()
				.sorted(Comparator.comparing(Enum::name))
				.toList();
	}
}
