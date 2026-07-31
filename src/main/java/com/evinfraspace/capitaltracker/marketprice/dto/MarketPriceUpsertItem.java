package com.evinfraspace.CapitalTracker.marketprice.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

import com.evinfraspace.CapitalTracker.common.CurrencyCode;

/**
 * Candidate market price for idempotent insert (skip if date already exists).
 */
public record MarketPriceUpsertItem(
		UUID instrumentId,
		LocalDate priceDate,
		BigDecimal price,
		CurrencyCode currency,
		String source
) {
}
