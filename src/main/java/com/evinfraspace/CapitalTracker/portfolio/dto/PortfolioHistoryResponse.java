package com.evinfraspace.CapitalTracker.portfolio.dto;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.evinfraspace.CapitalTracker.common.CurrencyCode;
import com.evinfraspace.CapitalTracker.portfolio.HistoryInterval;

public record PortfolioHistoryResponse(
		UUID accountId,
		LocalDate from,
		LocalDate to,
		HistoryInterval interval,
		CurrencyCode currency,
		List<PortfolioHistoryPoint> points
) {
	public PortfolioHistoryPoint firstPoint() {
		return points.isEmpty() ? null : points.getFirst();
	}

	public PortfolioHistoryPoint lastPoint() {
		return points.isEmpty() ? null : points.getLast();
	}
}
