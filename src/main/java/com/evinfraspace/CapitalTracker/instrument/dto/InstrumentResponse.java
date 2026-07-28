package com.evinfraspace.CapitalTracker.instrument.dto;

import java.util.UUID;

import com.evinfraspace.CapitalTracker.common.CurrencyCode;
import com.evinfraspace.CapitalTracker.instrument.Instrument;
import com.evinfraspace.CapitalTracker.instrument.InstrumentType;

public record InstrumentResponse(
		UUID id,
		String externalId,
		String ticker,
		String name,
		InstrumentType type,
		CurrencyCode currency
) {
	public static InstrumentResponse from(Instrument instrument) {
		return new InstrumentResponse(
				instrument.getId(),
				instrument.getExternalId(),
				instrument.getTicker(),
				instrument.getName(),
				instrument.getType(),
				instrument.getCurrency()
		);
	}
}
