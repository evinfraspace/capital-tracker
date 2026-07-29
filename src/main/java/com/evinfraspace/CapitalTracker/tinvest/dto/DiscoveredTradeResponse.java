package com.evinfraspace.CapitalTracker.tinvest.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record DiscoveredTradeResponse(
		UUID id,
		int sourceIndex,
		String tradeNumber,
		Instant occurredAt,
		BigDecimal quantity,
		BigDecimal priceAmount,
		String priceCurrency
) {
}
