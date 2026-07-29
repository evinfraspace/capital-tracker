package com.evinfraspace.CapitalTracker.marketprice.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

import com.evinfraspace.CapitalTracker.common.CurrencyCode;
import com.evinfraspace.CapitalTracker.marketprice.MarketPrice;

public record MarketPriceResponse(
		UUID id,
		UUID instrumentId,
		LocalDate priceDate,
		BigDecimal price,
		CurrencyCode currency,
		String source
) {
	public static MarketPriceResponse from(MarketPrice price) {
		return new MarketPriceResponse(
				price.getId(),
				price.getInstrumentId(),
				price.getPriceDate(),
				price.getPrice(),
				price.getCurrency(),
				price.getSource()
		);
	}
}
