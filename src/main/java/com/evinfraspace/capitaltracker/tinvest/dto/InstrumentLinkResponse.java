package com.evinfraspace.CapitalTracker.tinvest.dto;

import java.util.UUID;

public record InstrumentLinkResponse(
		UUID id,
		UUID instrumentId,
		String instrumentUid,
		String figi,
		String positionUid,
		String tickerClassCode
) {
}
