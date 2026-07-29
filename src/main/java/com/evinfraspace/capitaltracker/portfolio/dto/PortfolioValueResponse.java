package com.evinfraspace.CapitalTracker.portfolio.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.evinfraspace.CapitalTracker.common.CurrencyCode;
import com.evinfraspace.CapitalTracker.portfolio.PortfolioValuationStatus;

/**
 * Portfolio valuation at a date.
 *
 * <p>{@code currency} / {@code reportingCurrency} is the account reporting currency
 * ({@code BrokerAccount.baseCurrency}). Values in other currencies appear only in
 * {@code currencyBuckets}; they are never summed into {@code totalValue}.
 *
 * <p>When {@code valuationStatus == FX_REQUIRED}, {@code totalValue} is {@code null}.
 * Legacy scalar fields {@code cashBalance} and {@code positionsMarketValue} then reflect only
 * the reporting-currency bucket (may be zero), not a cross-currency aggregate.
 */
public record PortfolioValueResponse(
		UUID accountId,
		LocalDate date,
		CurrencyCode currency,
		BigDecimal cashBalance,
		BigDecimal positionsMarketValue,
		BigDecimal totalValue,
		List<PositionValueDto> positions,
		CurrencyCode reportingCurrency,
		PortfolioValuationStatus valuationStatus,
		List<CurrencyValueBucket> currencyBuckets,
		List<CurrencyCode> unconvertedCurrencies
) {
	/**
	 * Compatibility constructor for single-currency COMPLETE valuations used in unit tests.
	 */
	public PortfolioValueResponse(
			UUID accountId,
			LocalDate date,
			CurrencyCode currency,
			BigDecimal cashBalance,
			BigDecimal positionsMarketValue,
			BigDecimal totalValue,
			List<PositionValueDto> positions
	) {
		this(
				accountId,
				date,
				currency,
				cashBalance,
				positionsMarketValue,
				totalValue,
				positions,
				currency,
				PortfolioValuationStatus.COMPLETE,
				List.of(new CurrencyValueBucket(
						currency,
						cashBalance,
						positionsMarketValue,
						totalValue
				)),
				List.of()
		);
	}
}
