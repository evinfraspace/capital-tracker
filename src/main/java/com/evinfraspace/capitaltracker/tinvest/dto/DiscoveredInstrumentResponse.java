package com.evinfraspace.CapitalTracker.tinvest.dto;

import java.time.Instant;
import java.util.UUID;

import com.evinfraspace.CapitalTracker.tinvest.domain.InstrumentFetchStatus;

public record DiscoveredInstrumentResponse(
		UUID id,
		UUID discoveryRunId,
		String instrumentUid,
		String positionUid,
		String figi,
		String ticker,
		String classCode,
		String name,
		String instrumentType,
		String currency,
		Integer lot,
		String tradingStatus,
		Boolean apiTradeAvailableFlag,
		UUID linkedInternalInstrumentId,
		InstrumentFetchStatus fetchStatus,
		String fetchErrorCode,
		String fetchErrorMessage,
		Instant createdAt,
		long operationCount
) {
}
