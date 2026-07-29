package com.evinfraspace.CapitalTracker.portfolio.dto;

import java.math.BigDecimal;

import com.evinfraspace.CapitalTracker.common.CurrencyCode;

/**
 * Portfolio value components in a single currency. Values in different buckets must not be
 * summed without FX conversion.
 */
public record CurrencyValueBucket(
		CurrencyCode currency,
		BigDecimal cashBalance,
		BigDecimal positionsMarketValue,
		BigDecimal subtotal
) {
}
