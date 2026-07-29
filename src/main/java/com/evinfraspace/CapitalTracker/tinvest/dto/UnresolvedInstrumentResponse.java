package com.evinfraspace.CapitalTracker.tinvest.dto;

import java.util.UUID;

public record UnresolvedInstrumentResponse(
		String instrumentUid,
		String figi,
		String ticker,
		String classCode,
		long operationCount,
		UUID linkedInstrumentId
) {
}
