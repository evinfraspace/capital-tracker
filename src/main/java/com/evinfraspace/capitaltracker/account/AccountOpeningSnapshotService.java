package com.evinfraspace.CapitalTracker.account;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.evinfraspace.CapitalTracker.account.dto.OpeningSnapshotResponse;
import com.evinfraspace.CapitalTracker.account.dto.UpsertOpeningSnapshotRequest;
import com.evinfraspace.CapitalTracker.common.CurrencyCode;
import com.evinfraspace.CapitalTracker.common.error.DomainExceptions;
import com.evinfraspace.CapitalTracker.instrument.Instrument;
import com.evinfraspace.CapitalTracker.instrument.InstrumentRepository;
import com.evinfraspace.CapitalTracker.operation.PortfolioOperation;
import com.evinfraspace.CapitalTracker.operation.PortfolioOperationRepository;
import com.evinfraspace.CapitalTracker.portfolio.OpeningPortfolioState;
import com.evinfraspace.CapitalTracker.portfolio.OpeningPositionState;
import com.evinfraspace.CapitalTracker.portfolio.PortfolioTimelineValidator;

@Service
public class AccountOpeningSnapshotService {

	private final AccountOpeningSnapshotRepository snapshotRepository;
	private final BrokerAccountService accountService;
	private final InstrumentRepository instrumentRepository;
	private final PortfolioOperationRepository operationRepository;
	private final PortfolioTimelineValidator timelineValidator;
	private final OpeningPortfolioStateFactory stateFactory;
	private final OpeningSnapshotNormalizer normalizer;

	public AccountOpeningSnapshotService(
			AccountOpeningSnapshotRepository snapshotRepository,
			BrokerAccountService accountService,
			InstrumentRepository instrumentRepository,
			PortfolioOperationRepository operationRepository,
			PortfolioTimelineValidator timelineValidator,
			OpeningPortfolioStateFactory stateFactory,
			OpeningSnapshotNormalizer normalizer
	) {
		this.snapshotRepository = snapshotRepository;
		this.accountService = accountService;
		this.instrumentRepository = instrumentRepository;
		this.operationRepository = operationRepository;
		this.timelineValidator = timelineValidator;
		this.stateFactory = stateFactory;
		this.normalizer = normalizer;
	}

	@Transactional(readOnly = true)
	public Optional<OpeningSnapshotResponse> findByAccountId(UUID accountId) {
		accountService.requireAccount(accountId);
		return snapshotRepository.findByBrokerAccountId(accountId).map(OpeningSnapshotResponse::from);
	}

	@Transactional(readOnly = true)
	public OpeningPortfolioState loadOpeningState(UUID accountId) {
		Optional<AccountOpeningSnapshot> snapshot = snapshotRepository.findByBrokerAccountId(accountId);
		if (snapshot.isEmpty()) {
			return OpeningPortfolioState.empty();
		}
		Map<UUID, Instrument> instruments = loadInstruments(snapshot.get());
		return stateFactory.fromSnapshot(snapshot.get(), instruments);
	}

	@Transactional(readOnly = true)
	public Optional<AccountOpeningSnapshot> findEntityByAccountId(UUID accountId) {
		return snapshotRepository.findByBrokerAccountId(accountId);
	}

	@Transactional
	public OpeningSnapshotResponse createOrReplace(UUID accountId, UpsertOpeningSnapshotRequest request) {
		BrokerAccount account = accountService.requireAccountForUpdate(accountId);
		ValidatedOpeningPayload payload = validateRequest(request);

		List<PortfolioOperation> existingOps = operationRepository.findAllByAccountIdOrdered(account.getId());
		OpeningPortfolioState newState = payload.toState();
		timelineValidator.requireOperationsAfterOpening(account.getId(), newState, existingOps);
		timelineValidator.validateMergedTimeline(account.getId(), newState, existingOps, Set.of());

		Instant now = Instant.now();
		AccountOpeningSnapshot snapshot = snapshotRepository.findByBrokerAccountId(account.getId())
				.orElse(null);

		if (snapshot == null) {
			snapshot = new AccountOpeningSnapshot(
					UUID.randomUUID(),
					account.getId(),
					payload.effectiveAt(),
					payload.source(),
					payload.note(),
					now
			);
		}
		else {
			snapshot.setEffectiveAt(payload.effectiveAt());
			snapshot.setSource(payload.source());
			snapshot.setNote(payload.note());
			snapshot.setUpdatedAt(now);
			// Clear children and flush before insert so unique (snapshot, currency/instrument)
			// constraints are not violated by insert-before-delete batching.
			snapshot.replaceCashBalances(List.of());
			snapshot.replacePositions(List.of());
			snapshotRepository.saveAndFlush(snapshot);
		}

		List<AccountOpeningCashBalance> cashEntities = new ArrayList<>();
		for (Map.Entry<CurrencyCode, BigDecimal> entry : payload.cashByCurrency().entrySet()) {
			cashEntities.add(new AccountOpeningCashBalance(
					UUID.randomUUID(),
					snapshot,
					entry.getKey(),
					entry.getValue()
			));
		}
		List<AccountOpeningPosition> positionEntities = new ArrayList<>();
		for (OpeningPositionState position : payload.positions().values()) {
			positionEntities.add(new AccountOpeningPosition(
					UUID.randomUUID(),
					snapshot,
					position.instrumentId(),
					position.quantity(),
					position.valuationUnitPrice()
			));
		}
		snapshot.replaceCashBalances(cashEntities);
		snapshot.replacePositions(positionEntities);

		return OpeningSnapshotResponse.from(snapshotRepository.save(snapshot));
	}

	@Transactional
	public void delete(UUID accountId) {
		BrokerAccount account = accountService.requireAccountForUpdate(accountId);
		AccountOpeningSnapshot existing = snapshotRepository.findByBrokerAccountId(account.getId())
				.orElse(null);
		if (existing == null) {
			return;
		}

		List<PortfolioOperation> existingOps = operationRepository.findAllByAccountIdOrdered(account.getId());
		OpeningPortfolioState empty = OpeningPortfolioState.empty();
		try {
			timelineValidator.validateMergedTimeline(account.getId(), empty, existingOps, Set.of());
		}
		catch (RuntimeException ex) {
			throw DomainExceptions.openingSnapshotRequiredByExistingHistory(
					"Cannot delete opening snapshot for account " + account.getId()
							+ ": existing operations require opening cash or positions ("
							+ ex.getMessage() + ")"
			);
		}

		snapshotRepository.delete(existing);
	}

	private ValidatedOpeningPayload validateRequest(UpsertOpeningSnapshotRequest request) {
		if (request == null) {
			throw DomainExceptions.openingSnapshotInvalid("Opening snapshot request is required");
		}
		if (request.effectiveAt() == null) {
			throw DomainExceptions.openingSnapshotInvalid("effectiveAt is required");
		}
		if (request.source() == null) {
			throw DomainExceptions.openingSnapshotInvalid("source is required");
		}
		if (request.source() != OpeningSnapshotSource.MANUAL && request.source() != OpeningSnapshotSource.T_INVEST) {
			throw DomainExceptions.openingSnapshotInvalid("Unsupported opening snapshot source: " + request.source());
		}
		// Automatic T-Invest creation is out of scope; MANUAL is the supported write path.
		if (request.source() != OpeningSnapshotSource.MANUAL) {
			throw DomainExceptions.openingSnapshotInvalid(
					"Only MANUAL opening snapshot source is supported for create/replace in this release"
			);
		}

		List<UpsertOpeningSnapshotRequest.CashBalanceRequest> cashRequests =
				request.cashBalances() == null ? List.of() : request.cashBalances();
		List<UpsertOpeningSnapshotRequest.PositionRequest> positionRequests =
				request.positions() == null ? List.of() : request.positions();

		if (cashRequests.isEmpty() && positionRequests.isEmpty()) {
			throw DomainExceptions.openingSnapshotInvalid(
					"Opening snapshot must contain at least one cash balance or position"
			);
		}

		Map<CurrencyCode, BigDecimal> cashByCurrency = normalizer.normalizeCashBalances(cashRequests);

		List<UUID> requestedInstrumentIds = normalizer.collectInstrumentIds(positionRequests);
		Map<UUID, Instrument> instrumentsById = loadInstrumentsByIds(requestedInstrumentIds);
		Map<UUID, OpeningPositionState> positions = normalizer.normalizePositions(
				positionRequests,
				instrumentsById
		);

		String note = request.note() == null || request.note().isBlank() ? null : request.note().trim();
		return new ValidatedOpeningPayload(
				request.effectiveAt(),
				request.source(),
				note,
				cashByCurrency,
				positions
		);
	}

	private Map<UUID, Instrument> loadInstruments(AccountOpeningSnapshot snapshot) {
		List<UUID> ids = snapshot.getPositions().stream()
				.map(AccountOpeningPosition::getInstrumentId)
				.distinct()
				.toList();
		return loadInstrumentsByIds(ids);
	}

	private Map<UUID, Instrument> loadInstrumentsByIds(List<UUID> ids) {
		if (ids == null || ids.isEmpty()) {
			return Map.of();
		}
		Map<UUID, Instrument> map = new LinkedHashMap<>();
		for (Instrument instrument : instrumentRepository.findAllById(ids)) {
			map.put(instrument.getId(), instrument);
		}
		for (UUID id : ids) {
			if (!map.containsKey(id)) {
				throw DomainExceptions.notFound("Instrument not found: " + id);
			}
		}
		return map;
	}

	private record ValidatedOpeningPayload(
			Instant effectiveAt,
			OpeningSnapshotSource source,
			String note,
			Map<CurrencyCode, BigDecimal> cashByCurrency,
			Map<UUID, OpeningPositionState> positions
	) {
		OpeningPortfolioState toState() {
			return new OpeningPortfolioState(effectiveAt, cashByCurrency, positions);
		}
	}
}
