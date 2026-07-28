package com.evinfraspace.CapitalTracker.portfolio.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

public record PositionValueDto(
		UUID instrumentId,
		String ticker,
		BigDecimal quantity,
		BigDecimal marketPrice,
		LocalDate marketPriceDate,
		BigDecimal marketValue
) {
}
