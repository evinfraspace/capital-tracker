package com.evinfraspace.CapitalTracker.tinvest.application;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.evinfraspace.CapitalTracker.account.BrokerAccountService;
import com.evinfraspace.CapitalTracker.common.error.DomainException;
import com.evinfraspace.CapitalTracker.config.CapitalTrackerProperties;
import com.evinfraspace.CapitalTracker.operation.OperationType;
import com.evinfraspace.CapitalTracker.tinvest.TInvestErrorCodes;
import com.evinfraspace.CapitalTracker.tinvest.application.TInvestOperationClassifier.ClassificationResult;
import com.evinfraspace.CapitalTracker.tinvest.application.TInvestOperationClassifier.InstrumentContext;
import com.evinfraspace.CapitalTracker.tinvest.domain.BrokerExternalAccountLinkRepository;
import com.evinfraspace.CapitalTracker.tinvest.domain.DiscoveryRunStatus;
import com.evinfraspace.CapitalTracker.tinvest.domain.ExternalBrokerSource;
import com.evinfraspace.CapitalTracker.tinvest.domain.InstrumentFetchStatus;
import com.evinfraspace.CapitalTracker.tinvest.domain.MappingStatus;
import com.evinfraspace.CapitalTracker.tinvest.domain.StableIdKind;
import com.evinfraspace.CapitalTracker.tinvest.domain.TInvestDiscoveredInstrument;
import com.evinfraspace.CapitalTracker.tinvest.domain.TInvestDiscoveredInstrumentRepository;
import com.evinfraspace.CapitalTracker.tinvest.domain.TInvestDiscoveredOperation;
import com.evinfraspace.CapitalTracker.tinvest.domain.TInvestDiscoveredOperationRepository;
import com.evinfraspace.CapitalTracker.tinvest.domain.TInvestDiscoveredTrade;
import com.evinfraspace.CapitalTracker.tinvest.domain.TInvestDiscoveredTradeRepository;
import com.evinfraspace.CapitalTracker.tinvest.domain.TInvestDiscoveryRun;
import com.evinfraspace.CapitalTracker.tinvest.domain.TInvestDiscoveryRunRepository;
import com.evinfraspace.CapitalTracker.tinvest.domain.TInvestGateway;
import com.evinfraspace.CapitalTracker.tinvest.domain.TInvestInstrumentData;
import com.evinfraspace.CapitalTracker.tinvest.domain.TInvestMoneyAmount;
import com.evinfraspace.CapitalTracker.tinvest.domain.TInvestOperationData;
import com.evinfraspace.CapitalTracker.tinvest.domain.TInvestOperationsPage;
import com.evinfraspace.CapitalTracker.tinvest.domain.TInvestTradeData;
import com.evinfraspace.CapitalTracker.tinvest.dto.CreateDiscoveryRunRequest;
import com.evinfraspace.CapitalTracker.tinvest.dto.DiscoveredInstrumentResponse;
import com.evinfraspace.CapitalTracker.tinvest.dto.DiscoveredOperationResponse;
import com.evinfraspace.CapitalTracker.tinvest.dto.DiscoveredTradeResponse;
import com.evinfraspace.CapitalTracker.tinvest.dto.DiscoveryRunResponse;
import com.evinfraspace.CapitalTracker.tinvest.dto.InstrumentLinkReclassifyResponse;
import com.evinfraspace.CapitalTracker.tinvest.dto.OperationTypeSummaryResponse;
import com.evinfraspace.CapitalTracker.tinvest.dto.UnresolvedInstrumentResponse;

/**
 * Orchestrates read-only T-Invest discovery.
 * <p>
 * API calls (accounts, operations pagination, instrument fetches, retries) run without an open
 * DB transaction. Persistence uses {@link TInvestDiscoveryPersistenceService} short transactions.
 * Failure policy (MVP): FAILED runs store no partial operation/trade/instrument rows.
 */
@Service
public class TInvestDiscoveryService {

	private static final Logger log = LoggerFactory.getLogger(TInvestDiscoveryService.class);

	private final TInvestGateway gateway;
	private final CapitalTrackerProperties properties;
	private final TInvestDiscoveryRunRepository runRepository;
	private final TInvestDiscoveredOperationRepository operationRepository;
	private final TInvestDiscoveredInstrumentRepository instrumentRepository;
	private final TInvestDiscoveredTradeRepository tradeRepository;
	private final BrokerExternalAccountLinkRepository accountLinkRepository;
	private final BrokerAccountService accountService;
	private final TInvestInstrumentLinkService instrumentLinkService;
	private final TInvestDiscoveryPersistenceService persistenceService;

	public TInvestDiscoveryService(
			TInvestGateway gateway,
			CapitalTrackerProperties properties,
			TInvestDiscoveryRunRepository runRepository,
			TInvestDiscoveredOperationRepository operationRepository,
			TInvestDiscoveredInstrumentRepository instrumentRepository,
			TInvestDiscoveredTradeRepository tradeRepository,
			BrokerExternalAccountLinkRepository accountLinkRepository,
			BrokerAccountService accountService,
			TInvestInstrumentLinkService instrumentLinkService,
			TInvestDiscoveryPersistenceService persistenceService
	) {
		this.gateway = gateway;
		this.properties = properties;
		this.runRepository = runRepository;
		this.operationRepository = operationRepository;
		this.instrumentRepository = instrumentRepository;
		this.tradeRepository = tradeRepository;
		this.accountLinkRepository = accountLinkRepository;
		this.accountService = accountService;
		this.instrumentLinkService = instrumentLinkService;
		this.persistenceService = persistenceService;
	}

	public DiscoveryRunResponse runDiscovery(CreateDiscoveryRunRequest request) {
		String externalAccountId = request.externalAccountId().trim();
		if (!request.from().isBefore(request.to())) {
			throw new DomainException("BAD_REQUEST", "from must be strictly before to (half-open [from, to))", HttpStatus.BAD_REQUEST.value());
		}

		UUID internalAccountId = request.internalAccountId();
		if (internalAccountId != null) {
			accountService.requireAccount(internalAccountId);
		}
		else {
			internalAccountId = accountLinkRepository
					.findBySourceAndExternalAccountId(ExternalBrokerSource.T_INVESTMENTS, externalAccountId)
					.map(link -> link.getInternalAccountId())
					.orElse(null);
		}

		boolean accountKnown = gateway.getAccounts().stream()
				.anyMatch(account -> externalAccountId.equals(account.externalAccountId()));
		if (!accountKnown) {
			throw new DomainException(
					TInvestErrorCodes.T_INVEST_ACCOUNT_NOT_FOUND,
					"Unknown T-Invest account: " + externalAccountId,
					HttpStatus.NOT_FOUND.value()
			);
		}

		TInvestDiscoveryRun run = persistenceService.createRunningRun(
				externalAccountId,
				internalAccountId,
				request.from(),
				request.to()
		);

		CapitalTrackerProperties.TInvestProperties cfg = properties.getTInvest();
		int maxPages = Math.max(1, cfg.getMaxPages());
		int maxOperations = Math.max(1, cfg.getMaxOperations());
		int pageLimit = Math.min(Math.max(1, cfg.getPageLimit()), TInvestGateway.API_MAX_PAGE_LIMIT);

		Map<String, InstrumentEvidence> instrumentCache = new LinkedHashMap<>();
		List<CollectedOperation> collected = new ArrayList<>();
		Set<String> seenCursors = new HashSet<>();
		String cursor = null;
		int pagesLoaded = 0;
		int rowNumber = 0;

		try {
			while (true) {
				if (pagesLoaded >= maxPages) {
					throw limitExceeded("max-pages=" + maxPages);
				}
				if (rowNumber >= maxOperations) {
					throw limitExceeded("max-operations=" + maxOperations);
				}

				int remaining = maxOperations - rowNumber;
				int limit = Math.min(pageLimit, remaining);
				TInvestOperationsPage page = gateway.getOperations(
						externalAccountId,
						request.from(),
						request.to(),
						cursor,
						limit
				);
				pagesLoaded++;

				int indexInPage = 0;
				for (TInvestOperationData item : page.items()) {
					rowNumber++;
					indexInPage++;
					InstrumentEvidence evidence = resolveInstrument(item.instrumentUid(), instrumentCache);
					collected.add(new CollectedOperation(pagesLoaded, rowNumber, item, evidence));
					if (rowNumber >= maxOperations && (page.hasNext() || indexInPage < page.items().size())) {
						throw limitExceeded("max-operations=" + maxOperations);
					}
				}

				if (!page.hasNext()) {
					break;
				}
				String nextCursor = page.nextCursor();
				if (nextCursor == null || nextCursor.isBlank()) {
					break;
				}
				if (!seenCursors.add(nextCursor)) {
					throw new DomainException(
							TInvestErrorCodes.T_INVEST_INVALID_RESPONSE,
							"Repeating nextCursor detected; stopping discovery",
							HttpStatus.BAD_GATEWAY.value()
					);
				}
				cursor = nextCursor;
			}

			EvidenceBundle bundle = buildEvidence(run.getId(), externalAccountId, instrumentCache, collected);
			TInvestDiscoveryRun completed = persistenceService.completeRun(
					run.getId(),
					bundle.instruments(),
					bundle.operations(),
					bundle.trades(),
					pagesLoaded,
					bundle.mapped(),
					bundle.unsupported(),
					bundle.unresolved()
			);
			return toResponse(completed);
		}
		catch (DomainException ex) {
			persistenceService.markFailed(run.getId(), pagesLoaded, rowNumber, ex.getCode(), ex.getMessage());
			throw ex;
		}
		catch (RuntimeException ex) {
			log.error("Unexpected T-Invest discovery failure for run {}", run.getId(), ex);
			persistenceService.markFailed(
					run.getId(),
					pagesLoaded,
					rowNumber,
					TInvestErrorCodes.T_INVEST_DISCOVERY_INTERNAL_ERROR,
					"Unexpected discovery failure"
			);
			throw new DomainException(
					TInvestErrorCodes.T_INVEST_DISCOVERY_INTERNAL_ERROR,
					"Unexpected discovery failure",
					HttpStatus.INTERNAL_SERVER_ERROR.value()
			);
		}
	}

	@Transactional(readOnly = true)
	public DiscoveryRunResponse getRun(UUID runId) {
		return toResponse(requireRun(runId));
	}

	@Transactional(readOnly = true)
	public Page<DiscoveredOperationResponse> listOperations(
			UUID runId,
			String operationType,
			MappingStatus mappingStatus,
			String instrumentUid,
			String currency,
			Instant from,
			Instant to,
			int page,
			int size
	) {
		return listOperations(runId, operationType, mappingStatus, instrumentUid, currency, from, to, page, size, false);
	}

	@Transactional(readOnly = true)
	public Page<DiscoveredOperationResponse> listOperations(
			UUID runId,
			String operationType,
			MappingStatus mappingStatus,
			String instrumentUid,
			String currency,
			Instant from,
			Instant to,
			int page,
			int size,
			boolean includeRawPayload
	) {
		requireRun(runId);
		int safePage = Math.max(page, 0);
		int safeSize = Math.min(Math.max(size, 1), 200);
		Page<TInvestDiscoveredOperation> result = operationRepository.search(
				runId,
				blankToNull(operationType),
				mappingStatus,
				blankToNull(instrumentUid),
				blankToNull(currency),
				from,
				to,
				PageRequest.of(safePage, safeSize)
		);
		return mapOperationPage(runId, result, includeRawPayload);
	}

	@Transactional(readOnly = true)
	public DiscoveredOperationResponse getOperation(UUID runId, UUID operationId, boolean includeRawPayload) {
		requireRun(runId);
		TInvestDiscoveredOperation op = operationRepository.findById(operationId)
				.orElseThrow(() -> new DomainException(
						TInvestErrorCodes.T_INVEST_DISCOVERY_RUN_NOT_FOUND,
						"Discovered operation not found: " + operationId,
						HttpStatus.NOT_FOUND.value()
				));
		if (!runId.equals(op.getDiscoveryRunId())) {
			throw new DomainException(
					TInvestErrorCodes.T_INVEST_DISCOVERY_RUN_NOT_FOUND,
					"Discovered operation not found in run: " + operationId,
					HttpStatus.NOT_FOUND.value()
			);
		}
		Page<DiscoveredOperationResponse> page = mapOperationPage(runId, new PageImpl<>(List.of(op)), includeRawPayload);
		return page.getContent().getFirst();
	}

	@Transactional(readOnly = true)
	public Page<DiscoveredInstrumentResponse> listInstruments(
			UUID runId,
			InstrumentFetchStatus fetchStatus,
			Boolean linked,
			String ticker,
			String instrumentUid,
			int page,
			int size
	) {
		requireRun(runId);
		int safePage = Math.max(page, 0);
		int safeSize = Math.min(Math.max(size, 1), 200);
		Page<TInvestDiscoveredInstrument> result = instrumentRepository.search(
				runId,
				fetchStatus,
				linked,
				blankToNull(ticker),
				blankToNull(instrumentUid),
				PageRequest.of(safePage, safeSize)
		);
		Map<String, Long> counts = new HashMap<>();
		for (Object[] row : operationRepository.countGroupedByInstrumentUid(runId)) {
			counts.put((String) row[0], (Long) row[1]);
		}
		return result.map(inst -> toInstrumentResponse(inst, counts.getOrDefault(inst.getInstrumentUid(), 0L)));
	}

	@Transactional(readOnly = true)
	public List<OperationTypeSummaryResponse> operationTypeSummary(UUID runId) {
		requireRun(runId);
		List<Object[]> rows = operationRepository.aggregateByType(runId);
		List<OperationTypeSummaryResponse> result = new ArrayList<>();
		for (Object[] row : rows) {
			String type = (String) row[0];
			MappingStatus status = (MappingStatus) row[1];
			OperationType suggested = (OperationType) row[2];
			long count = (Long) row[3];
			String message = (String) row[4];
			result.add(new OperationTypeSummaryResponse(type, count, suggested, status, message));
		}
		return result;
	}

	@Transactional(readOnly = true)
	public List<UnresolvedInstrumentResponse> unresolvedInstruments(UUID runId) {
		requireRun(runId);
		Map<String, Long> counts = new LinkedHashMap<>();
		for (Object[] row : operationRepository.countGroupedByInstrumentUid(runId)) {
			counts.put((String) row[0], (Long) row[1]);
		}
		Set<String> uids = counts.keySet();
		if (uids.isEmpty()) {
			return List.of();
		}
		Map<String, UUID> links = instrumentLinkService.findLinkedInstrumentIds(uids);
		Map<String, TInvestDiscoveredInstrument> snapshots = instrumentRepository
				.findByDiscoveryRunIdAndInstrumentUidIn(runId, uids)
				.stream()
				.collect(Collectors.toMap(TInvestDiscoveredInstrument::getInstrumentUid, i -> i, (a, b) -> a));

		List<UnresolvedInstrumentResponse> result = new ArrayList<>();
		for (Map.Entry<String, Long> entry : counts.entrySet()) {
			String uid = entry.getKey();
			UUID linked = links.get(uid);
			if (linked != null) {
				continue;
			}
			TInvestDiscoveredInstrument snap = snapshots.get(uid);
			result.add(new UnresolvedInstrumentResponse(
					uid,
					snap == null ? null : snap.getFigi(),
					snap == null ? null : snap.getTicker(),
					snap == null ? null : snap.getClassCode(),
					entry.getValue(),
					null
			));
		}
		return result.stream()
				.sorted(Comparator.comparing(UnresolvedInstrumentResponse::operationCount).reversed()
						.thenComparing(UnresolvedInstrumentResponse::instrumentUid))
				.toList();
	}

	@Transactional(readOnly = true)
	public List<Map<String, Object>> export(UUID runId, boolean includeRawPayload) {
		TInvestDiscoveryRun run = requireRun(runId);
		List<TInvestDiscoveredOperation> ops = operationRepository.findByDiscoveryRunIdOrderByRowNumberAsc(runId);
		if (includeRawPayload) {
			CapitalTrackerProperties.TInvestProperties cfg = properties.getTInvest();
			int maxOps = Math.max(1, cfg.getExportMaxOperationsWithRaw());
			int maxBytes = Math.max(1, cfg.getExportMaxTotalRawBytes());
			if (ops.size() > maxOps) {
				throw new DomainException(
						TInvestErrorCodes.T_INVEST_EXPORT_LIMIT_EXCEEDED,
						"Export with raw payload exceeds max operations: " + ops.size() + " > " + maxOps,
						HttpStatus.PAYLOAD_TOO_LARGE.value()
				);
			}
			long totalRawBytes = 0L;
			for (TInvestDiscoveredOperation op : ops) {
				if (op.getRawPayload() != null) {
					totalRawBytes += op.getRawPayload().length();
				}
				if (totalRawBytes > maxBytes) {
					throw new DomainException(
							TInvestErrorCodes.T_INVEST_EXPORT_LIMIT_EXCEEDED,
							"Export with raw payload exceeds max total raw bytes: " + maxBytes,
							HttpStatus.PAYLOAD_TOO_LARGE.value()
					);
				}
			}
		}
		List<TInvestDiscoveredInstrument> instruments = instrumentRepository.findByDiscoveryRunIdOrderByInstrumentUidAsc(runId);
		Map<UUID, TInvestDiscoveredInstrument> instrumentsById = instruments.stream()
				.collect(Collectors.toMap(TInvestDiscoveredInstrument::getId, i -> i, (a, b) -> a));
		Map<String, TInvestDiscoveredInstrument> instrumentsByUid = instruments.stream()
				.collect(Collectors.toMap(TInvestDiscoveredInstrument::getInstrumentUid, i -> i, (a, b) -> a));
		List<UUID> opIds = ops.stream().map(TInvestDiscoveredOperation::getId).toList();
		Map<UUID, List<TInvestDiscoveredTrade>> tradesByOp = tradeRepository
				.findAllByDiscoveredOperationIdInOrderByDiscoveredOperationIdAscSourceIndexAsc(opIds)
				.stream()
				.collect(Collectors.groupingBy(TInvestDiscoveredTrade::getDiscoveredOperationId, LinkedHashMap::new, Collectors.toList()));

		List<Map<String, Object>> rows = new ArrayList<>();
		Map<String, Object> runMeta = new LinkedHashMap<>();
		runMeta.put("runId", run.getId());
		runMeta.put("externalAccountId", run.getExternalAccountId());
		runMeta.put("periodFrom", run.getPeriodFrom());
		runMeta.put("periodTo", run.getPeriodTo());
		runMeta.put("status", run.getStatus());
		runMeta.put("pagesLoaded", run.getPagesLoaded());
		runMeta.put("operationsLoaded", run.getOperationsLoaded());
		runMeta.put("mappedOperations", run.getMappedOperations());
		runMeta.put("unsupportedOperations", run.getUnsupportedOperations());
		runMeta.put("unresolvedInstruments", run.getUnresolvedInstruments());
		runMeta.put("errorCode", run.getErrorCode());
		Map<String, Object> runRow = new LinkedHashMap<>();
		runRow.put("run", runMeta);
		rows.add(runRow);

		for (TInvestDiscoveredOperation op : ops) {
			Map<String, Object> row = new LinkedHashMap<>();
			row.put("operationType", op.getOperationType());
			row.put("state", op.getState());
			row.put("occurredAt", op.getOccurredAt());
			row.put("description", op.getDescription());
			row.put("apiOperationId", op.getApiOperationId());
			row.put("apiOperationIdNote", "unstable API identifier");
			row.put("parentOperationId", op.getParentOperationId());
			row.put("instrumentUid", op.getInstrumentUid());
			row.put("positionUid", op.getPositionUid());
			row.put("figi", op.getFigi());
			row.put("ticker", op.getTicker());
			row.put("classCode", op.getClassCode());
			row.put("paymentAmount", op.getPayment());
			row.put("paymentCurrency", op.getPaymentCurrency());
			row.put("priceAmount", op.getPrice());
			row.put("priceCurrency", op.getPriceCurrency());
			row.put("commissionAmount", op.getCommission());
			row.put("commissionCurrency", op.getCommissionCurrency());
			row.put("accruedInterestAmount", op.getAccruedInterestAmount());
			row.put("accruedInterestCurrency", op.getAccruedInterestCurrency());
			row.put("quantity", op.getQuantity());
			row.put("quantityDone", op.getQuantityDone());
			row.put("tradeCount", op.getTradeCount());
			row.put("childOperationCount", op.getChildOperationCount());
			row.put("trades", tradesByOp.getOrDefault(op.getId(), List.of()).stream().map(this::tradeExport).toList());
			TInvestDiscoveredInstrument snap = op.getDiscoveredInstrumentId() != null
					? instrumentsById.get(op.getDiscoveredInstrumentId())
					: (op.getInstrumentUid() == null ? null : instrumentsByUid.get(op.getInstrumentUid()));
			if (snap != null) {
				row.put("discoveredInstrument", instrumentExport(snap));
			}
			row.put("mappingStatus", op.getMappingStatus());
			row.put("suggestedCapitalTrackerType", op.getSuggestedCapitalTrackerType());
			row.put("mappingMessage", op.getMappingMessage());
			row.put("stableIdCandidate", op.getStableIdCandidate());
			row.put("stableIdKind", op.getStableIdKind());
			row.put("provisionalFingerprintNote", "PROVISIONAL — not used for automatic deduplication");
			if (includeRawPayload) {
				row.put("rawPayload", op.getRawPayload());
				row.put("rawPayloadTruncated", op.isRawPayloadTruncated());
			}
			rows.add(row);
		}
		return rows;
	}

	@Transactional
	public InstrumentLinkReclassifyResponse reclassifyAfterLink(
			String instrumentUid,
			UUID linkedInstrumentId,
			String linkedInstrumentTicker,
			UUID requestedRunId
	) {
		String uid = instrumentUid.trim();
		List<TInvestDiscoveredInstrument> snapshots = instrumentRepository
				.findByInstrumentUidOrderByCreatedAtDescIdDesc(uid);
		for (TInvestDiscoveredInstrument snapshot : snapshots) {
			snapshot.setLinkedInternalInstrumentId(linkedInstrumentId);
		}
		if (!snapshots.isEmpty()) {
			instrumentRepository.saveAll(snapshots);
		}

		List<TInvestDiscoveredOperation> operations = operationRepository.findByInstrumentUid(uid);
		List<UUID> opIds = operations.stream().map(TInvestDiscoveredOperation::getId).toList();
		Map<UUID, List<TInvestDiscoveredTrade>> tradesByOp = opIds.isEmpty()
				? Map.of()
				: tradeRepository
						.findAllByDiscoveredOperationIdInOrderByDiscoveredOperationIdAscSourceIndexAsc(opIds)
						.stream()
						.collect(Collectors.groupingBy(
								TInvestDiscoveredTrade::getDiscoveredOperationId,
								LinkedHashMap::new,
								Collectors.toList()
						));

		Map<UUID, TInvestDiscoveredInstrument> snapshotByRun = snapshots.stream()
				.collect(Collectors.toMap(
						TInvestDiscoveredInstrument::getDiscoveryRunId,
						s -> s,
						(a, b) -> a
				));

		int reclassified = 0;
		Set<UUID> runIds = new HashSet<>();
		for (TInvestDiscoveredOperation op : operations) {
			runIds.add(op.getDiscoveryRunId());
			TInvestDiscoveredInstrument snap = snapshotByRun.get(op.getDiscoveryRunId());
			InstrumentContext ctx = InstrumentContext.linkedOk();
			if (snap != null && snap.getFetchStatus() == InstrumentFetchStatus.FAILED) {
				ctx = new InstrumentContext(true, InstrumentFetchStatus.FAILED, snap.getFetchErrorCode());
			}
			TInvestOperationData data = toClassificationData(op, tradesByOp.getOrDefault(op.getId(), List.of()));
			ClassificationResult result = TInvestOperationClassifier.classify(data, ctx);
			MappingStatus before = op.getMappingStatus();
			OperationType beforeType = op.getSuggestedCapitalTrackerType();
			String beforeMsg = op.getMappingMessage();
			op.setMappingStatus(result.status());
			op.setSuggestedCapitalTrackerType(result.suggestedType());
			op.setMappingMessage(truncate(result.message(), 1024));
			if (before != result.status()
					|| !Objects.equals(beforeType, result.suggestedType())
					|| !Objects.equals(beforeMsg, op.getMappingMessage())) {
				reclassified++;
			}
		}
		if (!operations.isEmpty()) {
			operationRepository.saveAll(operations);
		}
		for (UUID runId : runIds) {
			persistenceService.updateRunCounters(runId);
		}

		List<TInvestDiscoveryRun> updatedRunEntities = runIds.isEmpty()
				? List.of()
				: runRepository.findByIdInOrderByCreatedAtDescIdDesc(runIds);
		List<InstrumentLinkReclassifyResponse.UpdatedRunSummary> updatedRuns = updatedRunEntities.stream()
				.map(r -> new InstrumentLinkReclassifyResponse.UpdatedRunSummary(
						r.getId(),
						r.getStatus(),
						r.getMappedOperations(),
						r.getUnsupportedOperations(),
						r.getUnresolvedInstruments(),
						r.getOperationsLoaded()
				))
				.toList();

		DiscoveryRunResponse requestedRun = null;
		if (requestedRunId != null && runIds.contains(requestedRunId)) {
			requestedRun = toResponse(requireRun(requestedRunId));
		}

		return InstrumentLinkReclassifyResponse.of(
				uid,
				linkedInstrumentId,
				linkedInstrumentTicker,
				snapshots.size(),
				reclassified,
				updatedRuns,
				requestedRun
		);
	}

	private Page<DiscoveredOperationResponse> mapOperationPage(
			UUID runId,
			Page<TInvestDiscoveredOperation> result,
			boolean includeRawPayload
	) {
		List<TInvestDiscoveredOperation> content = result.getContent();
		Set<String> uids = content.stream()
				.map(TInvestDiscoveredOperation::getInstrumentUid)
				.filter(uid -> uid != null && !uid.isBlank())
				.collect(Collectors.toCollection(HashSet::new));
		Map<String, UUID> links = instrumentLinkService.findLinkedInstrumentIds(uids);
		Map<String, TInvestDiscoveredInstrument> snapshots = uids.isEmpty()
				? Map.of()
				: instrumentRepository.findByDiscoveryRunIdAndInstrumentUidIn(runId, uids).stream()
						.collect(Collectors.toMap(TInvestDiscoveredInstrument::getInstrumentUid, i -> i, (a, b) -> a));
		List<UUID> opIds = content.stream().map(TInvestDiscoveredOperation::getId).toList();
		Map<UUID, List<TInvestDiscoveredTrade>> tradesByOp = opIds.isEmpty()
				? Map.of()
				: tradeRepository.findAllByDiscoveredOperationIdInOrderByDiscoveredOperationIdAscSourceIndexAsc(opIds).stream()
						.collect(Collectors.groupingBy(TInvestDiscoveredTrade::getDiscoveredOperationId, LinkedHashMap::new, Collectors.toList()));

		List<DiscoveredOperationResponse> mapped = content.stream()
				.map(op -> toOperationResponse(
						op,
						includeRawPayload,
						links.get(op.getInstrumentUid()),
						op.getInstrumentUid() == null ? null : snapshots.get(op.getInstrumentUid()),
						tradesByOp.getOrDefault(op.getId(), List.of())
				))
				.toList();
		return new PageImpl<>(mapped, result.getPageable(), result.getTotalElements());
	}

	private EvidenceBundle buildEvidence(
			UUID runId,
			String externalAccountId,
			Map<String, InstrumentEvidence> instrumentCache,
			List<CollectedOperation> collected
	) {
		Instant now = Instant.now();
		Map<String, TInvestDiscoveredInstrument> instruments = new LinkedHashMap<>();
		for (Map.Entry<String, InstrumentEvidence> entry : instrumentCache.entrySet()) {
			InstrumentEvidence ev = entry.getValue();
			instruments.put(entry.getKey(), toInstrumentEntity(runId, entry.getKey(), ev, now));
		}

		List<TInvestDiscoveredOperation> operations = new ArrayList<>();
		List<TInvestDiscoveredTrade> trades = new ArrayList<>();
		int mapped = 0;
		int unsupported = 0;
		int unresolved = 0;

		for (CollectedOperation collectedOp : collected) {
			TInvestOperationData item = collectedOp.item();
			InstrumentEvidence evidence = collectedOp.evidence();
			InstrumentContext ctx = toInstrumentContext(evidence);
			ClassificationResult classification = TInvestOperationClassifier.classify(item, ctx);
			if (classification.status() == MappingStatus.MAPPED_CANDIDATE) {
				mapped++;
			}
			else if (classification.status() == MappingStatus.UNSUPPORTED) {
				unsupported++;
			}
			else if (classification.status() == MappingStatus.UNRESOLVED_INSTRUMENT) {
				unresolved++;
			}

			UUID opId = UUID.randomUUID();
			UUID discoveredInstrumentId = null;
			if (item.instrumentUid() != null && !item.instrumentUid().isBlank()) {
				TInvestDiscoveredInstrument snap = instruments.get(item.instrumentUid());
				if (snap != null) {
					discoveredInstrumentId = snap.getId();
				}
			}

			String fingerprint = TInvestProvisionalFingerprint.compute(externalAccountId, item);
			List<TInvestTradeData> tradeData = item.trades() == null ? List.of() : item.trades();
			String tradeNumbers = formatTradeNumbers(tradeData);
			String paymentCurrency = currencyOf(item.payment());
			String priceCurrency = currencyOf(item.price());
			String commissionCurrency = currencyOf(item.commission());
			String accruedCurrency = currencyOf(item.accruedInterest());
			String legacyCurrency = firstNonNull(paymentCurrency, priceCurrency, commissionCurrency, accruedCurrency);

			operations.add(new TInvestDiscoveredOperation(
					opId,
					runId,
					collectedOp.pageNumber(),
					collectedOp.rowNumber(),
					item.cursor(),
					item.apiOperationId(),
					item.parentOperationId(),
					item.operationType(),
					item.apiOperationTypeCode(),
					item.state(),
					truncate(item.description(), 1024),
					item.occurredAt(),
					item.instrumentUid(),
					item.positionUid(),
					item.figi(),
					item.ticker(),
					item.classCode(),
					moneyValue(item.payment()),
					paymentCurrency,
					moneyValue(item.price()),
					priceCurrency,
					moneyValue(item.commission()),
					commissionCurrency,
					moneyValue(item.accruedInterest()),
					accruedCurrency,
					item.quantity(),
					item.quantityDone(),
					legacyCurrency,
					tradeNumbers,
					tradeData.size(),
					item.childOperationsCount(),
					discoveredInstrumentId,
					classification.status(),
					classification.suggestedType(),
					truncate(classification.message(), 1024),
					item.diagnosticPayload(),
					item.diagnosticPayloadTruncated(),
					fingerprint,
					StableIdKind.PROVISIONAL
			));

			for (int i = 0; i < tradeData.size(); i++) {
				TInvestTradeData trade = tradeData.get(i);
				trades.add(new TInvestDiscoveredTrade(
						UUID.randomUUID(),
						opId,
						i,
						trade.tradeNumber(),
						trade.tradedAt(),
						trade.quantity(),
						trade.price() == null ? null : trade.price().value(),
						trade.price() == null ? null : trade.price().currency(),
						now
				));
			}
		}

		return new EvidenceBundle(
				List.copyOf(instruments.values()),
				operations,
				trades,
				mapped,
				unsupported,
				unresolved
		);
	}

	private InstrumentEvidence resolveInstrument(String instrumentUid, Map<String, InstrumentEvidence> cache) {
		if (instrumentUid == null || instrumentUid.isBlank()) {
			return InstrumentEvidence.missingUid();
		}
		return cache.computeIfAbsent(instrumentUid, uid -> {
			Optional<UUID> linked = instrumentLinkService.findLinkedInstrumentId(uid);
			try {
				TInvestInstrumentData remote = gateway.getInstrument(uid);
				return new InstrumentEvidence(
						linked.orElse(null),
						remote,
						InstrumentFetchStatus.FETCHED,
						null,
						null
				);
			}
			catch (DomainException ex) {
				if (TInvestDiscoveryErrorClassifier.isFatalForDiscovery(ex)) {
					throw ex;
				}
				String code = ex.getCode();
				InstrumentFetchStatus status = TInvestErrorCodes.INSTRUMENT_UID_MISSING.equals(code)
						? InstrumentFetchStatus.MISSING_UID
						: InstrumentFetchStatus.FAILED;
				if (!TInvestDiscoveryErrorClassifier.isLocalInstrumentError(code)) {
					code = TInvestErrorCodes.INSTRUMENT_FETCH_FAILED;
					status = InstrumentFetchStatus.FAILED;
				}
				return new InstrumentEvidence(
						linked.orElse(null),
						null,
						status,
						code,
						truncate(ex.getMessage(), 1024)
				);
			}
			catch (RuntimeException ex) {
				log.error("Unexpected failure fetching T-Invest instrument {}", uid, ex);
				throw new DomainException(
						TInvestErrorCodes.T_INVEST_DISCOVERY_INTERNAL_ERROR,
						"Unexpected instrument fetch failure",
						HttpStatus.INTERNAL_SERVER_ERROR.value()
				);
			}
		});
	}

	private static InstrumentContext toInstrumentContext(InstrumentEvidence evidence) {
		if (evidence.fetchStatus() == InstrumentFetchStatus.MISSING_UID) {
			return InstrumentContext.missingUid();
		}
		if (evidence.linkedInstrumentId() != null) {
			return new InstrumentContext(true, evidence.fetchStatus(), evidence.fetchErrorCode());
		}
		return InstrumentContext.unlinked(evidence.fetchStatus(), evidence.fetchErrorCode());
	}

	private static TInvestDiscoveredInstrument toInstrumentEntity(
			UUID runId,
			String uid,
			InstrumentEvidence evidence,
			Instant now
	) {
		TInvestInstrumentData remote = evidence.remote();
		return new TInvestDiscoveredInstrument(
				UUID.randomUUID(),
				runId,
				uid,
				remote == null ? null : remote.positionUid(),
				remote == null ? null : remote.figi(),
				remote == null ? null : remote.ticker(),
				remote == null ? null : remote.classCode(),
				remote == null ? null : remote.name(),
				remote == null ? null : remote.type(),
				remote == null ? null : remote.currency(),
				remote == null ? null : remote.lot(),
				remote == null ? null : remote.tradingStatus(),
				remote == null ? null : remote.apiTradeAvailable(),
				evidence.linkedInstrumentId(),
				evidence.fetchStatus(),
				evidence.fetchErrorCode(),
				evidence.fetchErrorMessage(),
				now
		);
	}

	private TInvestOperationData toClassificationData(
			TInvestDiscoveredOperation op,
			List<TInvestDiscoveredTrade> trades
	) {
		List<TInvestTradeData> tradeData = trades.stream()
				.map(t -> new TInvestTradeData(
						t.getTradeNumber(),
						t.getOccurredAt(),
						t.getQuantity(),
						t.getPriceAmount() == null && t.getPriceCurrency() == null
								? null
								: new TInvestMoneyAmount(t.getPriceAmount(), t.getPriceCurrency())
				))
				.toList();
		return new TInvestOperationData(
				op.getCursor(),
				op.getApiOperationId(),
				op.getParentOperationId(),
				op.getOperationType(),
				op.getApiOperationTypeCode(),
				op.getState(),
				op.getDescription(),
				op.getOccurredAt(),
				op.getInstrumentUid(),
				op.getPositionUid(),
				op.getFigi(),
				op.getTicker(),
				op.getClassCode(),
				money(op.getPayment(), op.getPaymentCurrency()),
				money(op.getPrice(), op.getPriceCurrency()),
				money(op.getCommission(), op.getCommissionCurrency()),
				money(op.getAccruedInterestAmount(), op.getAccruedInterestCurrency()),
				op.getQuantity(),
				op.getQuantityDone(),
				tradeData,
				op.getChildOperationCount(),
				op.getRawPayload(),
				op.isRawPayloadTruncated()
		);
	}

	private DomainException limitExceeded(String detail) {
		return new DomainException(
				TInvestErrorCodes.T_INVEST_DISCOVERY_LIMIT_EXCEEDED,
				"Discovery limit exceeded: " + detail,
				HttpStatus.PAYLOAD_TOO_LARGE.value()
		);
	}

	private TInvestDiscoveryRun requireRun(UUID runId) {
		return runRepository.findById(runId)
				.orElseThrow(() -> new DomainException(
						TInvestErrorCodes.T_INVEST_DISCOVERY_RUN_NOT_FOUND,
						"Discovery run not found: " + runId,
						HttpStatus.NOT_FOUND.value()
				));
	}

	private DiscoveryRunResponse toResponse(TInvestDiscoveryRun run) {
		return new DiscoveryRunResponse(
				run.getId(),
				run.getExternalAccountId(),
				run.getInternalAccountId(),
				run.getPeriodFrom(),
				run.getPeriodTo(),
				run.getStatus(),
				run.getCreatedAt(),
				run.getCompletedAt(),
				run.getPagesLoaded(),
				run.getOperationsLoaded(),
				run.getMappedOperations(),
				run.getUnsupportedOperations(),
				run.getUnresolvedInstruments(),
				run.getErrorCode(),
				run.getErrorMessage()
		);
	}

	private DiscoveredOperationResponse toOperationResponse(
			TInvestDiscoveredOperation op,
			boolean includeRawPayload,
			UUID linked,
			TInvestDiscoveredInstrument instrument,
			List<TInvestDiscoveredTrade> trades
	) {
		return new DiscoveredOperationResponse(
				op.getId(),
				op.getPageNumber(),
				op.getRowNumber(),
				op.getCursor(),
				op.getApiOperationId(),
				op.getParentOperationId(),
				op.getOperationType(),
				op.getApiOperationTypeCode(),
				op.getState(),
				op.getDescription(),
				op.getOccurredAt(),
				op.getInstrumentUid(),
				op.getPositionUid(),
				op.getFigi(),
				op.getTicker(),
				op.getClassCode(),
				op.getPayment(),
				op.getPaymentCurrency(),
				op.getPrice(),
				op.getPriceCurrency(),
				op.getCommission(),
				op.getCommissionCurrency(),
				op.getAccruedInterestAmount(),
				op.getAccruedInterestCurrency(),
				op.getQuantity(),
				op.getQuantityDone(),
				op.getCurrency(),
				op.getTradeNumbers(),
				op.getTradeCount(),
				op.getChildOperationCount(),
				trades.stream().map(this::toTradeResponse).toList(),
				instrument == null ? null : toInstrumentSummary(instrument),
				op.getMappingStatus(),
				op.getSuggestedCapitalTrackerType(),
				op.getMappingMessage(),
				includeRawPayload ? op.getRawPayload() : null,
				includeRawPayload && op.isRawPayloadTruncated(),
				op.getStableIdCandidate(),
				op.getStableIdKind(),
				linked != null ? linked : (instrument == null ? null : instrument.getLinkedInternalInstrumentId())
		);
	}

	private DiscoveredTradeResponse toTradeResponse(TInvestDiscoveredTrade trade) {
		return new DiscoveredTradeResponse(
				trade.getId(),
				trade.getSourceIndex(),
				trade.getTradeNumber(),
				trade.getOccurredAt(),
				trade.getQuantity(),
				trade.getPriceAmount(),
				trade.getPriceCurrency()
		);
	}

	private DiscoveredInstrumentResponse toInstrumentResponse(TInvestDiscoveredInstrument instrument, long operationCount) {
		return new DiscoveredInstrumentResponse(
				instrument.getId(),
				instrument.getDiscoveryRunId(),
				instrument.getInstrumentUid(),
				instrument.getPositionUid(),
				instrument.getFigi(),
				instrument.getTicker(),
				instrument.getClassCode(),
				instrument.getName(),
				instrument.getInstrumentType(),
				instrument.getCurrency(),
				instrument.getLot(),
				instrument.getTradingStatus(),
				instrument.getApiTradeAvailableFlag(),
				instrument.getLinkedInternalInstrumentId(),
				instrument.getFetchStatus(),
				instrument.getFetchErrorCode(),
				instrument.getFetchErrorMessage(),
				instrument.getCreatedAt(),
				operationCount
		);
	}

	private Map<String, Object> toInstrumentSummary(TInvestDiscoveredInstrument instrument) {
		Map<String, Object> map = new LinkedHashMap<>();
		map.put("id", instrument.getId());
		map.put("instrumentUid", instrument.getInstrumentUid());
		map.put("name", instrument.getName());
		map.put("ticker", instrument.getTicker());
		map.put("classCode", instrument.getClassCode());
		map.put("instrumentType", instrument.getInstrumentType());
		map.put("currency", instrument.getCurrency());
		map.put("lot", instrument.getLot());
		map.put("fetchStatus", instrument.getFetchStatus());
		map.put("fetchErrorCode", instrument.getFetchErrorCode());
		map.put("linkedInternalInstrumentId", instrument.getLinkedInternalInstrumentId());
		return map;
	}

	private Map<String, Object> instrumentExport(TInvestDiscoveredInstrument snap) {
		Map<String, Object> map = new LinkedHashMap<>();
		map.put("instrumentUid", snap.getInstrumentUid());
		map.put("positionUid", snap.getPositionUid());
		map.put("figi", snap.getFigi());
		map.put("ticker", snap.getTicker());
		map.put("classCode", snap.getClassCode());
		map.put("name", snap.getName());
		map.put("instrumentType", snap.getInstrumentType());
		map.put("currency", snap.getCurrency());
		map.put("lot", snap.getLot());
		map.put("tradingStatus", snap.getTradingStatus());
		map.put("apiTradeAvailableFlag", snap.getApiTradeAvailableFlag());
		map.put("fetchStatus", snap.getFetchStatus());
		map.put("fetchErrorCode", snap.getFetchErrorCode());
		map.put("fetchErrorMessage", snap.getFetchErrorMessage());
		map.put("linkedInternalInstrumentId", snap.getLinkedInternalInstrumentId());
		return map;
	}

	private Map<String, Object> tradeExport(TInvestDiscoveredTrade trade) {
		Map<String, Object> map = new LinkedHashMap<>();
		map.put("sourceIndex", trade.getSourceIndex());
		map.put("tradeNumber", trade.getTradeNumber());
		map.put("occurredAt", trade.getOccurredAt());
		map.put("quantity", trade.getQuantity());
		map.put("priceAmount", trade.getPriceAmount());
		map.put("priceCurrency", trade.getPriceCurrency());
		return map;
	}

	private static String formatTradeNumbers(List<TInvestTradeData> trades) {
		if (trades == null || trades.isEmpty()) {
			return null;
		}
		return trades.stream()
				.map(TInvestTradeData::tradeNumber)
				.filter(Objects::nonNull)
				.map(String::trim)
				.filter(s -> !s.isEmpty())
				.collect(Collectors.joining(","));
	}

	private static BigDecimal moneyValue(TInvestMoneyAmount amount) {
		return amount == null ? null : amount.value();
	}

	private static String currencyOf(TInvestMoneyAmount amount) {
		return amount == null ? null : amount.currency();
	}

	private static TInvestMoneyAmount money(BigDecimal value, String currency) {
		if (value == null && (currency == null || currency.isBlank())) {
			return null;
		}
		return new TInvestMoneyAmount(value, currency);
	}

	private static String firstNonNull(String... values) {
		for (String value : values) {
			if (value != null && !value.isBlank()) {
				return value;
			}
		}
		return null;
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

	private static String blankToNull(String value) {
		if (value == null || value.isBlank()) {
			return null;
		}
		return value.trim();
	}

	private record CollectedOperation(int pageNumber, int rowNumber, TInvestOperationData item, InstrumentEvidence evidence) {
	}

	private record InstrumentEvidence(
			UUID linkedInstrumentId,
			TInvestInstrumentData remote,
			InstrumentFetchStatus fetchStatus,
			String fetchErrorCode,
			String fetchErrorMessage
	) {
		static InstrumentEvidence missingUid() {
			return new InstrumentEvidence(null, null, InstrumentFetchStatus.MISSING_UID, TInvestErrorCodes.INSTRUMENT_UID_MISSING, null);
		}
	}

	private record EvidenceBundle(
			List<TInvestDiscoveredInstrument> instruments,
			List<TInvestDiscoveredOperation> operations,
			List<TInvestDiscoveredTrade> trades,
			int mapped,
			int unsupported,
			int unresolved
	) {
	}
}
