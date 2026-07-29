package com.evinfraspace.CapitalTracker.portfolio;

import java.math.BigDecimal;
import java.util.Objects;
import java.util.UUID;

import com.evinfraspace.CapitalTracker.common.CurrencyCode;

/**
 * Opening position quantity and valuation unit price at tracking start.
 * {@code valuationUnitPrice} is not cost basis and does not participate in realised P&amp;L.
 */
public record OpeningPositionState(
		UUID instrumentId,
		BigDecimal quantity,
		BigDecimal valuationUnitPrice,
		CurrencyCode currency
) {
	public OpeningPositionState {
		Objects.requireNonNull(instrumentId, "instrumentId");
		Objects.requireNonNull(quantity, "quantity");
		Objects.requireNonNull(valuationUnitPrice, "valuationUnitPrice");
		Objects.requireNonNull(currency, "currency");
	}
}
