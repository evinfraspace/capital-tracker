package com.evinfraspace.CapitalTracker.portfolio.dto;

import java.math.BigDecimal;
import java.time.LocalDate;

public record PortfolioHistoryPoint(
		LocalDate date,
		BigDecimal totalValue,
		BigDecimal cumulativeNetExternalInvested,
		BigDecimal cumulativeInvestmentResult
) {
}
