package com.evinfraspace.CapitalTracker.web;

import java.math.BigDecimal;
import java.time.LocalDate;

import com.evinfraspace.CapitalTracker.common.CurrencyCode;
import com.evinfraspace.CapitalTracker.instrument.InstrumentType;

/**
 * HTML view of a valued position with instrument display fields.
 */
public record PositionView(
		String ticker,
		String instrumentName,
		InstrumentType instrumentType,
		BigDecimal quantity,
		BigDecimal marketPrice,
		LocalDate marketPriceDate,
		BigDecimal marketValue,
		CurrencyCode currency
) {
}
