package com.evinfraspace.CapitalTracker.portfolio.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

import com.evinfraspace.CapitalTracker.common.CurrencyCode;

public record PositionValueDto(
		UUID instrumentId,
		String ticker,
		BigDecimal quantity,
		BigDecimal marketPrice,
		LocalDate marketPriceDate,
		BigDecimal marketValue,
		CurrencyCode currency
) {
}
