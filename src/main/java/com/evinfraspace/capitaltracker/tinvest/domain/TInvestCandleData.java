package com.evinfraspace.CapitalTracker.tinvest.domain;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * Daily candle close from MarketDataService.GetCandles (domain DTO, no protobuf).
 */
public record TInvestCandleData(
		Instant time,
		BigDecimal close,
		boolean complete
) {
}
