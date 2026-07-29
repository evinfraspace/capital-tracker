package com.evinfraspace.CapitalTracker.portfolio.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

import com.evinfraspace.CapitalTracker.common.CurrencyCode;

public record PortfolioChangeResponse(
		UUID accountId,
		LocalDate from,
		LocalDate to,
		CurrencyCode currency,
		BigDecimal startValue,
		BigDecimal endValue,
		BigDecimal deposits,
		BigDecimal withdrawals,
		BigDecimal netExternalCashFlow,
		BigDecimal investmentResult,
		BigDecimal dividends,
		BigDecimal coupons,
		BigDecimal fees,
		BigDecimal taxes,
		BigDecimal residualMarketAndTradingResult
) {
}
