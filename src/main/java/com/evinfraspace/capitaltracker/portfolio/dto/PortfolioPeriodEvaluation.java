package com.evinfraspace.CapitalTracker.portfolio.dto;

/**
 * Single coherent evaluation of a portfolio period for dashboard and related use-cases.
 */
public record PortfolioPeriodEvaluation(
		PortfolioChangeResponse change,
		PortfolioValueResponse endValue,
		PortfolioHistoryResponse history
) {
}
