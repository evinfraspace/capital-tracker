package com.evinfraspace.CapitalTracker.portfolio.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.evinfraspace.CapitalTracker.common.CurrencyCode;

public record PortfolioValueResponse(
		UUID accountId,
		LocalDate date,
		CurrencyCode currency,
		BigDecimal cashBalance,
		BigDecimal positionsMarketValue,
		BigDecimal totalValue,
		List<PositionValueDto> positions
) {
}
