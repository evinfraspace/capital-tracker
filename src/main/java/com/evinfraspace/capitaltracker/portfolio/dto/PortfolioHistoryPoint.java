package com.evinfraspace.CapitalTracker.portfolio.dto;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * One point on the portfolio history chart.
 *
 * <p>{@code cumulativeNetExternalFlow} — sum of external deposits minus withdrawals
 * strictly after the period start valuation and up to this point (flows inside the selected period).
 *
 * <p>{@code periodBaseline} — {@code startValue + cumulativeNetExternalFlow}, i.e. capital
 * without the investment result of the period. On the first point {@code periodBaseline = startValue}.
 *
 * <p>{@code cumulativeNetExternalInvested} — compatibility alias equal to
 * {@code cumulativeNetExternalFlow} (kept for existing REST clients).
 *
 * <p>{@code cumulativeInvestmentResult = totalValue - periodBaseline}.
 */
public record PortfolioHistoryPoint(
		LocalDate date,
		BigDecimal totalValue,
		BigDecimal periodBaseline,
		BigDecimal cumulativeNetExternalFlow,
		BigDecimal cumulativeInvestmentResult,
		BigDecimal cumulativeNetExternalInvested
) {
	public static PortfolioHistoryPoint of(
			LocalDate date,
			BigDecimal totalValue,
			BigDecimal periodBaseline,
			BigDecimal cumulativeNetExternalFlow,
			BigDecimal cumulativeInvestmentResult
	) {
		return new PortfolioHistoryPoint(
				date,
				totalValue,
				periodBaseline,
				cumulativeNetExternalFlow,
				cumulativeInvestmentResult,
				cumulativeNetExternalFlow
		);
	}
}
