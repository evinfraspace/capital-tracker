package com.evinfraspace.CapitalTracker.tinvest.dto;

import java.util.UUID;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

public record LinkInstrumentRequest(
		@NotBlank String instrumentUid,
		@NotNull UUID instrumentId,
		String figi,
		String positionUid,
		String ticker,
		String classCode,
		UUID requestedRunId
) {
	/**
	 * Backwards-compatible constructor for callers that do not pass a discovery run context.
	 */
	public LinkInstrumentRequest(
			String instrumentUid,
			UUID instrumentId,
			String figi,
			String positionUid,
			String ticker,
			String classCode
	) {
		this(instrumentUid, instrumentId, figi, positionUid, ticker, classCode, null);
	}
}
