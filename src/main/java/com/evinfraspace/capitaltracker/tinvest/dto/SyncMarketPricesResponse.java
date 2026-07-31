package com.evinfraspace.CapitalTracker.tinvest.dto;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public record SyncMarketPricesResponse(
		LocalDateRange period,
		int instrumentsRequested,
		int instrumentsSynced,
		int instrumentsFailed,
		int pricesInserted,
		int pricesSkipped,
		List<InstrumentFailure> failures
) {
	public record LocalDateRange(LocalDate fromDate, LocalDate toDate) {
	}

	public record InstrumentFailure(UUID instrumentId, String instrumentUid, String code, String message) {
	}
}
