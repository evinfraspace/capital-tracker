package com.evinfraspace.CapitalTracker.tinvest.domain;

import java.math.BigDecimal;
import java.time.Instant;

public record TInvestTradeData(
		String tradeNumber,
		Instant tradedAt,
		BigDecimal quantity,
		TInvestMoneyAmount price
) {
}
