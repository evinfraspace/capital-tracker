package com.evinfraspace.CapitalTracker.tinvest.dto;

import java.time.Instant;
import java.util.UUID;

import com.evinfraspace.CapitalTracker.tinvest.domain.DiscoveryRunStatus;

public record DiscoveryRunResponse(
		UUID id,
		String externalAccountId,
		UUID internalAccountId,
		Instant from,
		Instant to,
		DiscoveryRunStatus status,
		Instant createdAt,
		Instant completedAt,
		int pagesLoaded,
		int operationsLoaded,
		int mappedOperations,
		int unsupportedOperations,
		int unresolvedInstruments,
		String errorCode,
		String errorMessage
) {
}
