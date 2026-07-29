package com.evinfraspace.CapitalTracker.tinvest.application;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.evinfraspace.CapitalTracker.common.error.DomainException;
import com.evinfraspace.CapitalTracker.tinvest.TInvestErrorCodes;
import com.evinfraspace.CapitalTracker.tinvest.domain.DiscoveryRunStatus;
import com.evinfraspace.CapitalTracker.tinvest.domain.MappingStatus;
import com.evinfraspace.CapitalTracker.tinvest.domain.TInvestDiscoveredInstrument;
import com.evinfraspace.CapitalTracker.tinvest.domain.TInvestDiscoveredInstrumentRepository;
import com.evinfraspace.CapitalTracker.tinvest.domain.TInvestDiscoveredOperation;
import com.evinfraspace.CapitalTracker.tinvest.domain.TInvestDiscoveredOperationRepository;
import com.evinfraspace.CapitalTracker.tinvest.domain.TInvestDiscoveredTrade;
import com.evinfraspace.CapitalTracker.tinvest.domain.TInvestDiscoveredTradeRepository;
import com.evinfraspace.CapitalTracker.tinvest.domain.TInvestDiscoveryRun;
import com.evinfraspace.CapitalTracker.tinvest.domain.TInvestDiscoveryRunRepository;

/**
 * Short transactional collaborator for discovery persistence.
 * API calls must happen outside these methods so JDBC connections are not held during gRPC.
 * <p>
 * MVP failure policy: on FAILED, do not persist partial operation/trade/instrument evidence rows.
 * Only the run row is updated to FAILED with error metadata.
 */
@Service
public class TInvestDiscoveryPersistenceService {

	private final TInvestDiscoveryRunRepository runRepository;
	private final TInvestDiscoveredOperationRepository operationRepository;
	private final TInvestDiscoveredInstrumentRepository instrumentRepository;
	private final TInvestDiscoveredTradeRepository tradeRepository;

	public TInvestDiscoveryPersistenceService(
			TInvestDiscoveryRunRepository runRepository,
			TInvestDiscoveredOperationRepository operationRepository,
			TInvestDiscoveredInstrumentRepository instrumentRepository,
			TInvestDiscoveredTradeRepository tradeRepository
	) {
		this.runRepository = runRepository;
		this.operationRepository = operationRepository;
		this.instrumentRepository = instrumentRepository;
		this.tradeRepository = tradeRepository;
	}

	@Transactional(propagation = Propagation.REQUIRES_NEW)
	public TInvestDiscoveryRun createRunningRun(
			String externalAccountId,
			UUID internalAccountId,
			Instant periodFrom,
			Instant periodTo
	) {
		return runRepository.save(new TInvestDiscoveryRun(
				UUID.randomUUID(),
				externalAccountId,
				internalAccountId,
				periodFrom,
				periodTo,
				DiscoveryRunStatus.RUNNING,
				Instant.now()
		));
	}

	@Transactional(propagation = Propagation.REQUIRES_NEW)
	public TInvestDiscoveryRun completeRun(
			UUID runId,
			List<TInvestDiscoveredInstrument> instruments,
			List<TInvestDiscoveredOperation> operations,
			List<TInvestDiscoveredTrade> trades,
			int pagesLoaded,
			int mapped,
			int unsupported,
			int unresolved
	) {
		TInvestDiscoveryRun run = requireRun(runId);
		if (!instruments.isEmpty()) {
			instrumentRepository.saveAll(instruments);
		}
		if (!operations.isEmpty()) {
			operationRepository.saveAll(operations);
		}
		if (!trades.isEmpty()) {
			tradeRepository.saveAll(trades);
		}
		run.setStatus(DiscoveryRunStatus.COMPLETED);
		run.setCompletedAt(Instant.now());
		run.setPagesLoaded(pagesLoaded);
		run.setOperationsLoaded(operations.size());
		run.setMappedOperations(mapped);
		run.setUnsupportedOperations(unsupported);
		run.setUnresolvedInstruments(unresolved);
		run.setErrorCode(null);
		run.setErrorMessage(null);
		return runRepository.save(run);
	}

	@Transactional(propagation = Propagation.REQUIRES_NEW)
	public TInvestDiscoveryRun markFailed(
			UUID runId,
			int pagesLoaded,
			int operationsLoaded,
			String errorCode,
			String errorMessage
	) {
		TInvestDiscoveryRun run = requireRun(runId);
		run.setStatus(DiscoveryRunStatus.FAILED);
		run.setCompletedAt(Instant.now());
		run.setPagesLoaded(pagesLoaded);
		run.setOperationsLoaded(operationsLoaded);
		run.setMappedOperations(0);
		run.setUnsupportedOperations(0);
		run.setUnresolvedInstruments(0);
		run.setErrorCode(truncate(errorCode, 64));
		run.setErrorMessage(truncate(errorMessage, 2048));
		return runRepository.save(run);
	}

	@Transactional
	public void updateRunCounters(UUID runId) {
		TInvestDiscoveryRun run = requireRun(runId);
		long mapped = operationRepository.countByDiscoveryRunIdAndMappingStatus(runId, MappingStatus.MAPPED_CANDIDATE);
		long unsupported = operationRepository.countByDiscoveryRunIdAndMappingStatus(runId, MappingStatus.UNSUPPORTED);
		long unresolved = operationRepository.countByDiscoveryRunIdAndMappingStatus(runId, MappingStatus.UNRESOLVED_INSTRUMENT);
		run.setMappedOperations((int) mapped);
		run.setUnsupportedOperations((int) unsupported);
		run.setUnresolvedInstruments((int) unresolved);
		runRepository.save(run);
	}

	private TInvestDiscoveryRun requireRun(UUID runId) {
		return runRepository.findById(runId)
				.orElseThrow(() -> new DomainException(
						TInvestErrorCodes.T_INVEST_DISCOVERY_RUN_NOT_FOUND,
						"Discovery run not found: " + runId,
						404
				));
	}

	private static String truncate(String value, int max) {
		if (value == null) {
			return null;
		}
		if (value.length() <= max) {
			return value;
		}
		return value.substring(0, max);
	}
}
