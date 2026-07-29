package com.evinfraspace.CapitalTracker.tinvest.dto;

import java.util.List;
import java.util.UUID;

import com.evinfraspace.CapitalTracker.tinvest.domain.DiscoveryRunStatus;
import com.evinfraspace.CapitalTracker.tinvest.domain.ExternalBrokerSource;
import com.evinfraspace.CapitalTracker.tinvest.domain.ExternalIdentifierType;

/**
 * Result of instrument linking + reclassification across all affected discovery runs.
 * Source + identifier type + value is global; counters are returned per updated run.
 */
public record InstrumentLinkReclassifyResponse(
		String source,
		String identifierType,
		String identifierValue,
		UUID linkedInternalInstrumentId,
		String linkedInternalInstrumentTicker,
		int updatedSnapshots,
		int reclassifiedOperations,
		List<UpdatedRunSummary> updatedRuns,
		DiscoveryRunResponse requestedRun
) {
	public static InstrumentLinkReclassifyResponse of(
			String identifierValue,
			UUID linkedInternalInstrumentId,
			String linkedInternalInstrumentTicker,
			int updatedSnapshots,
			int reclassifiedOperations,
			List<UpdatedRunSummary> updatedRuns,
			DiscoveryRunResponse requestedRun
	) {
		return new InstrumentLinkReclassifyResponse(
				ExternalBrokerSource.T_INVESTMENTS.name(),
				ExternalIdentifierType.INSTRUMENT_UID.name(),
				identifierValue,
				linkedInternalInstrumentId,
				linkedInternalInstrumentTicker,
				updatedSnapshots,
				reclassifiedOperations,
				List.copyOf(updatedRuns),
				requestedRun
		);
	}

	public record UpdatedRunSummary(
			UUID runId,
			DiscoveryRunStatus status,
			int mappedOperations,
			int unsupportedOperations,
			int unresolvedInstruments,
			int operationsLoaded
	) {
	}
}
