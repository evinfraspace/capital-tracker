package com.evinfraspace.CapitalTracker.tinvest.domain;

/**
 * Instrument snapshot from InstrumentsService.GetInstrumentBy (UID).
 */
public record TInvestInstrumentData(
		String instrumentUid,
		String positionUid,
		String figi,
		String ticker,
		String classCode,
		String name,
		String type,
		String currency,
		int lot,
		boolean apiTradeAvailable,
		String tradingStatus
) {
}
