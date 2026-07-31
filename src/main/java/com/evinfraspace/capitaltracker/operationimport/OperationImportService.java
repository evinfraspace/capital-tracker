package com.evinfraspace.CapitalTracker.operationimport;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.evinfraspace.CapitalTracker.account.AccountOpeningSnapshot;
import com.evinfraspace.CapitalTracker.account.AccountOpeningSnapshotService;
import com.evinfraspace.CapitalTracker.account.BrokerAccount;
import com.evinfraspace.CapitalTracker.account.BrokerAccountService;
import com.evinfraspace.CapitalTracker.common.MoneyMath;
import com.evinfraspace.CapitalTracker.common.error.DomainException;
import com.evinfraspace.CapitalTracker.common.error.DomainExceptions;
import com.evinfraspace.CapitalTracker.config.CapitalTrackerProperties;
import com.evinfraspace.CapitalTracker.instrument.Instrument;
import com.evinfraspace.CapitalTracker.instrument.InstrumentRepository;
import com.evinfraspace.CapitalTracker.operation.NormalizedOperationMoney;
import com.evinfraspace.CapitalTracker.operation.OperationMonetaryNormalizer;
import com.evinfraspace.CapitalTracker.operation.OperationSource;
import com.evinfraspace.CapitalTracker.operation.OperationType;
import com.evinfraspace.CapitalTracker.operation.OperationValidator;
import com.evinfraspace.CapitalTracker.operation.PortfolioOperation;
import com.evinfraspace.CapitalTracker.operation.PortfolioOperationRepository;
import com.evinfraspace.CapitalTracker.operation.PortfolioOperationService;
import com.evinfraspace.CapitalTracker.operation.dto.CreateOperationRequest;
import com.evinfraspace.CapitalTracker.operationimport.dto.ImportBatchResponse;
import com.evinfraspace.CapitalTracker.operationimport.dto.OperationImportBatchSummary;
import com.evinfraspace.CapitalTracker.portfolio.OpeningPortfolioState;
import com.evinfraspace.CapitalTracker.portfolio.PortfolioTimelineValidator;
import com.evinfraspace.CapitalTracker.portfolio.PortfolioTimelineValidator.TimelineFailure;
import com.evinfraspace.CapitalTracker.portfolio.PortfolioTimelineValidator.TimelineFailureKind;

/**
 * Universal batch import application service.
 *
 * <p>Broker adapters convert external data into {@link NormalizedImportBatch} and call this
 * service directly. Preview never creates {@link PortfolioOperation}; confirm re-validates
 * under account + batch locks and persists {@code NEW} rows only (partial confirm).
 * {@code INVALID}/{@code CONFLICT}/{@code DUPLICATE} rows stay out of the portfolio.
 * A batch is confirmable when at least one {@code NEW} row remains after validation,
 * or when there are no {@code INVALID}/{@code CONFLICT} rows (all-duplicate no-op confirm).
 *
 * <p>Timeline order (preview, confirm, and persisted history) is always
 * {@link PortfolioTimelineValidator#TIMELINE_ORDER}:
 * occurredAt → sourceOrder (nulls last) → externalId (nulls last) → createdAt → id.
 * {@code sourceOrder} need not be unique; {@code sourceOperationId}/{@code externalId} is the
 * final stable tie-breaker.
 *
 * <p>Account {@code baseCurrency} is reporting currency only — import rows may use any supported
 * currency. Instrument-linked types must match the instrument currency. Parent inline fee plus an
 * equal child FEE is rejected as {@link ImportErrorCodes#DUPLICATE_FEE_REPRESENTATION}.
 *
 * <p>Successful monetary normalization writes the full {@link NormalizedOperationMoney} onto the
 * import item so preview response and confirm share identical accounting fields.
 */
@Service
public class OperationImportService {

	private final OperationImportBatchRepository batchRepository;
	private final OperationImportItemRepository itemRepository;
	private final PortfolioOperationRepository operationRepository;
	private final InstrumentRepository instrumentRepository;
	private final BrokerAccountService accountService;
	private final AccountOpeningSnapshotService openingSnapshotService;
	private final PortfolioTimelineValidator timelineValidator;
	private final CapitalTrackerProperties properties;

	public OperationImportService(
			OperationImportBatchRepository batchRepository,
			OperationImportItemRepository itemRepository,
			PortfolioOperationRepository operationRepository,
			InstrumentRepository instrumentRepository,
			BrokerAccountService accountService,
			AccountOpeningSnapshotService openingSnapshotService,
			PortfolioTimelineValidator timelineValidator,
			CapitalTrackerProperties properties
	) {
		this.batchRepository = batchRepository;
		this.itemRepository = itemRepository;
		this.operationRepository = operationRepository;
		this.instrumentRepository = instrumentRepository;
		this.accountService = accountService;
		this.openingSnapshotService = openingSnapshotService;
		this.timelineValidator = timelineValidator;
		this.properties = properties;
	}

	@Transactional
	public ImportBatchResponse preview(NormalizedImportBatch normalized) {
		Objects.requireNonNull(normalized, "normalized batch is required");
		if (normalized.source() == null) {
			throw DomainExceptions.badRequest("INVALID_IMPORT_SOURCE", "Import source is required");
		}
		if (normalized.source() == OperationSource.MANUAL) {
			throw DomainExceptions.badRequest(
					"INVALID_IMPORT_SOURCE",
					"MANUAL is not a valid import source; use GENERIC_JSON or a broker source"
			);
		}

		List<NormalizedImportOperation> operations = normalized.operations() == null
				? List.of()
				: List.copyOf(normalized.operations());
		int maxSize = properties.getImport().getMaxBatchSize();
		if (operations.size() > maxSize) {
			throw DomainExceptions.importBatchTooLarge(operations.size(), maxSize);
		}
		if (operations.isEmpty()) {
			throw DomainExceptions.badRequest("IMPORT_BATCH_EMPTY", "Import batch must contain at least one operation");
		}

		BrokerAccount account = accountService.requireAccount(normalized.accountId());
		AccountOpeningSnapshot openingEntity = openingSnapshotService.findEntityByAccountId(account.getId())
				.orElse(null);
		OpeningPortfolioState openingState = openingSnapshotService.loadOpeningState(account.getId());

		Instant now = Instant.now();
		OperationImportBatch batch = new OperationImportBatch(
				UUID.randomUUID(),
				account.getId(),
				normalized.source(),
				ImportBatchStatus.PREVIEWED,
				now
		);
		batch.setTotalItems(operations.size());
		if (openingEntity != null) {
			batch.setOpeningSnapshotId(openingEntity.getId());
			batch.setOpeningSnapshotVersion(openingEntity.getVersion());
		}

		Map<UUID, Instrument> instruments = loadInstruments(operations);
		Set<String> existingExternalIds = loadExistingExternalIds(account.getId(), normalized.source(), operations);

		List<OperationImportItem> items = new ArrayList<>(operations.size());
		Map<String, Integer> firstSeenRow = new HashMap<>();
		int rowNumber = 1;
		for (NormalizedImportOperation op : operations) {
			OperationImportItem item = buildItem(batch.getId(), rowNumber, op);
			classifyRow(item, account, openingState, instruments, existingExternalIds, firstSeenRow, op.settlementAmount());
			items.add(item);
			rowNumber++;
		}

		applyDuplicateFeeProtection(account.getId(), normalized.source(), items);
		applyTimelineValidation(account.getId(), openingState, batch, items);
		refreshBatchCounters(batch, items);
		batchRepository.save(batch);
		itemRepository.saveAll(items);
		return toResponse(batch, items, instruments);
	}

	/**
	 * Confirm a previously previewed batch. Re-validates under locks; does not trust preview state.
	 * Already confirmed batches return the existing result (idempotent).
	 */
	@Transactional
	public ImportBatchResponse confirm(UUID batchId) {
		OperationImportBatch batch = batchRepository.findByIdForUpdate(batchId)
				.orElseThrow(() -> DomainExceptions.importBatchNotFound(batchId));

		if (batch.getStatus() == ImportBatchStatus.CONFIRMED) {
			return getById(batchId);
		}
		if (batch.getStatus() == ImportBatchStatus.CANCELLED) {
			throw DomainExceptions.importBatchNotConfirmable("Import batch is cancelled: " + batchId);
		}
		if (batch.getStatus() == ImportBatchStatus.FAILED) {
			throw DomainExceptions.importBatchNotConfirmable("Import batch is failed: " + batchId);
		}
		if (batch.getStatus() != ImportBatchStatus.PREVIEWED) {
			throw DomainExceptions.importBatchNotConfirmable("Import batch is not confirmable: " + batchId);
		}

		BrokerAccount account = accountService.requireAccountForUpdate(batch.getAccountId());
		OpeningPortfolioState openingState = openingSnapshotService.loadOpeningState(account.getId());
		AccountOpeningSnapshot currentSnapshot = openingSnapshotService.findEntityByAccountId(account.getId())
				.orElse(null);
		// Snapshot id/version from preview are informational; timeline is always revalidated.
		if (currentSnapshot != null) {
			batch.setOpeningSnapshotId(currentSnapshot.getId());
			batch.setOpeningSnapshotVersion(currentSnapshot.getVersion());
		}
		else {
			batch.setOpeningSnapshotId(null);
			batch.setOpeningSnapshotVersion(null);
		}

		List<OperationImportItem> items = itemRepository.findByBatchIdOrderByRowNumberAsc(batchId);

		Map<UUID, Instrument> instruments = loadInstrumentsFromItems(items);
		Set<String> existingExternalIds = loadExistingExternalIdsFromItems(
				account.getId(),
				batch.getSource(),
				items
		);

		Map<String, Integer> firstSeenRow = new HashMap<>();
		for (OperationImportItem item : items) {
			if (item.getStatus() == ImportItemStatus.IMPORTED) {
				continue;
			}
			item.clearError();
			item.setCreatedPortfolioOperationId(null);
			// Confirm recomputes settlement; client consistency was checked at preview.
			reclassifyStoredItem(item, account, openingState, instruments, existingExternalIds, firstSeenRow);
		}

		applyDuplicateFeeProtection(account.getId(), batch.getSource(), items);
		applyTimelineValidation(account.getId(), openingState, batch, items);

		List<OperationImportItem> newItems = items.stream()
				.filter(i -> i.getStatus() == ImportItemStatus.NEW)
				.toList();

		Instant createdAt = Instant.now();
		List<PortfolioOperation> toSave = new ArrayList<>(newItems.size());
		Map<UUID, OperationImportItem> byOperationId = new LinkedHashMap<>();
		for (OperationImportItem item : newItems) {
			UUID operationId = UUID.randomUUID();
			PortfolioOperation operation = toPortfolioOperation(
					operationId,
					account.getId(),
					batch,
					item,
					createdAt
			);
			toSave.add(operation);
			byOperationId.put(operationId, item);
		}

		List<PortfolioOperation> existing = operationRepository.findAllByAccountIdOrdered(account.getId());
		List<PortfolioOperation> merged = new ArrayList<>(existing.size() + toSave.size());
		merged.addAll(existing);
		merged.addAll(toSave);

		// Peel timeline failures until the remaining NEW set is consistent (partial confirm).
		while (!toSave.isEmpty()) {
			TimelineFailure failure = timelineValidator.findFirstFailure(openingState, merged);
			if (failure == null) {
				break;
			}
			int conflictBefore = (int) items.stream().filter(i -> i.getStatus() == ImportItemStatus.CONFLICT).count();
			attributeTimelineFailure(failure, byOperationId, toSave);
			int conflictAfter = (int) items.stream().filter(i -> i.getStatus() == ImportItemStatus.CONFLICT).count();
			if (conflictAfter <= conflictBefore) {
				break;
			}
			newItems = items.stream().filter(i -> i.getStatus() == ImportItemStatus.NEW).toList();
			toSave = new ArrayList<>(newItems.size());
			byOperationId = new LinkedHashMap<>();
			for (OperationImportItem item : newItems) {
				UUID operationId = UUID.randomUUID();
				PortfolioOperation operation = toPortfolioOperation(
						operationId,
						account.getId(),
						batch,
						item,
						createdAt
				);
				toSave.add(operation);
				byOperationId.put(operationId, item);
			}
			merged = new ArrayList<>(existing.size() + toSave.size());
			merged.addAll(existing);
			merged.addAll(toSave);
		}

		refreshBatchCounters(batch, items);

		if (!batch.isConfirmable()) {
			batch.setErrorCode("IMPORT_BATCH_NOT_CONFIRMABLE");
			batch.setErrorMessage("Import batch has no confirmable NEW rows; no operations were saved");
			batchRepository.save(batch);
			itemRepository.saveAll(items);
			return toResponse(batch, items, instruments);
		}

		for (Map.Entry<UUID, OperationImportItem> entry : byOperationId.entrySet()) {
			OperationImportItem item = entry.getValue();
			item.setStatus(ImportItemStatus.IMPORTED);
			item.setCreatedPortfolioOperationId(entry.getKey());
			item.clearError();
		}

		if (!toSave.isEmpty()) {
			operationRepository.saveAll(toSave);
		}

		batch.setStatus(ImportBatchStatus.CONFIRMED);
		batch.setConfirmedAt(createdAt);
		batch.setConfirmable(false);
		batch.setErrorCode(null);
		batch.setErrorMessage(null);
		refreshBatchCounters(batch, items);
		batchRepository.save(batch);
		itemRepository.saveAll(items);

		return toResponse(batch, items, instruments);
	}

	@Transactional
	public ImportBatchResponse cancel(UUID batchId) {
		OperationImportBatch batch = batchRepository.findByIdForUpdate(batchId)
				.orElseThrow(() -> DomainExceptions.importBatchNotFound(batchId));
		if (batch.getStatus() == ImportBatchStatus.CONFIRMED) {
			throw DomainExceptions.conflict(
					"IMPORT_BATCH_ALREADY_CONFIRMED",
					"Confirmed import batch cannot be cancelled: " + batchId
			);
		}
		if (batch.getStatus() == ImportBatchStatus.CANCELLED) {
			return getById(batchId);
		}
		batch.setStatus(ImportBatchStatus.CANCELLED);
		batch.setConfirmable(false);
		batchRepository.save(batch);
		return getById(batchId);
	}

	@Transactional(readOnly = true)
	public ImportBatchResponse getById(UUID batchId) {
		OperationImportBatch batch = batchRepository.findById(batchId)
				.orElseThrow(() -> DomainExceptions.importBatchNotFound(batchId));
		List<OperationImportItem> items = itemRepository.findByBatchIdOrderByRowNumberAsc(batchId);
		Map<UUID, Instrument> instruments = loadInstrumentsFromItems(items);
		return toResponse(batch, items, instruments);
	}

	@Transactional(readOnly = true)
	public Page<OperationImportBatchSummary> searchSummaries(
			UUID accountId,
			OperationSource source,
			ImportBatchStatus status,
			Instant createdFrom,
			Instant createdTo,
			Pageable pageable
	) {
		Page<OperationImportBatch> page = batchRepository.search(
				accountId, source, status, createdFrom, createdTo, pageable
		);
		Set<UUID> accountIds = page.getContent().stream()
				.map(OperationImportBatch::getAccountId)
				.collect(Collectors.toSet());
		Map<UUID, String> names = accountService.namesByIds(accountIds);
		return page.map(batch -> OperationImportBatchSummary.from(
				batch,
				names.getOrDefault(batch.getAccountId(), null)
		));
	}

	private void classifyRow(
			OperationImportItem item,
			BrokerAccount account,
			OpeningPortfolioState openingState,
			Map<UUID, Instrument> instruments,
			Set<String> existingExternalIds,
			Map<String, Integer> firstSeenRow,
			BigDecimal clientSettlementAmount
	) {
		if (item.getSourceOperationId() == null || item.getSourceOperationId().isBlank()) {
			item.markError(ImportItemStatus.INVALID, ImportErrorCodes.MISSING_SOURCE_OPERATION_ID,
					"sourceOperationId is required");
			return;
		}
		if (item.getSourceOrder() < 0) {
			item.markError(ImportItemStatus.INVALID, ImportErrorCodes.INVALID_SOURCE_ORDER,
					"sourceOrder must be non-negative");
			return;
		}

		if (openingState != null && openingState.isPresent()
				&& !item.getOccurredAt().isAfter(openingState.effectiveAt())) {
			item.markError(
					ImportItemStatus.INVALID,
					ImportErrorCodes.OPERATION_NOT_AFTER_OPENING_SNAPSHOT,
					"Operation at " + item.getOccurredAt()
							+ " must be strictly after opening snapshot effectiveAt "
							+ openingState.effectiveAt()
							+ " for account " + account.getId()
			);
			return;
		}

		Integer firstRow = firstSeenRow.putIfAbsent(item.getSourceOperationId(), item.getRowNumber());
		if (firstRow != null) {
			item.markError(
					ImportItemStatus.INVALID,
					ImportErrorCodes.DUPLICATE_SOURCE_OPERATION_ID,
					"Duplicate sourceOperationId within batch (first at row " + firstRow + "): "
							+ item.getSourceOperationId()
			);
			return;
		}

		if (existingExternalIds.contains(item.getSourceOperationId())) {
			item.setStatus(ImportItemStatus.DUPLICATE);
			item.setErrorCode(ImportErrorCodes.DUPLICATE_EXISTING_OPERATION);
			item.setErrorMessage("Operation already imported for account/source/sourceOperationId: "
					+ item.getSourceOperationId());
			return;
		}

		if (item.getCurrency() == null) {
			item.markError(
					ImportItemStatus.INVALID,
					ImportErrorCodes.INVALID_CURRENCY,
					"Operation currency is required"
			);
			return;
		}

		String parentId = item.getParentExternalId();
		if (parentId != null && parentId.equals(item.getSourceOperationId())) {
			item.markError(
					ImportItemStatus.INVALID,
					ImportErrorCodes.INVALID_PARENT_REFERENCE,
					"parentSourceOperationId must not equal sourceOperationId"
			);
			return;
		}

		Instrument instrument = null;
		if (item.getInstrumentId() != null) {
			instrument = instruments.get(item.getInstrumentId());
			if (instrument == null) {
				item.markError(
						ImportItemStatus.INVALID,
						ImportErrorCodes.UNKNOWN_INSTRUMENT,
						"Instrument not found: " + item.getInstrumentId()
				);
				return;
			}
		}

		if (OperationValidator.requiresInstrument(item.getType())) {
			if (instrument == null) {
				item.markError(
						ImportItemStatus.INVALID,
						ImportErrorCodes.INVALID_OPERATION,
						"Instrument is required for operation type " + item.getType()
				);
				return;
			}
			if (item.getCurrency() != instrument.getCurrency()) {
				item.markError(
						ImportItemStatus.INVALID,
						ImportErrorCodes.OPERATION_INSTRUMENT_CURRENCY_MISMATCH,
						"Operation currency " + item.getCurrency()
								+ " does not match instrument currency " + instrument.getCurrency()
				);
				return;
			}
		}

		try {
			CreateOperationRequest request = toCreateRequest(account.getId(), item, clientSettlementAmount);
			OperationValidator.validate(request);
			PortfolioOperationService.validateOperationCurrency(request, instrument);
			NormalizedOperationMoney money = OperationMonetaryNormalizer.normalize(request);
			item.setStatus(ImportItemStatus.NEW);
			item.applyNormalizedMoney(money);
			item.clearError();
		}
		catch (DomainException ex) {
			item.markError(ImportItemStatus.INVALID, mapOperationError(ex.getCode()), ex.getMessage());
		}
	}

	private void reclassifyStoredItem(
			OperationImportItem item,
			BrokerAccount account,
			OpeningPortfolioState openingState,
			Map<UUID, Instrument> instruments,
			Set<String> existingExternalIds,
			Map<String, Integer> firstSeenRow
	) {
		classifyRow(item, account, openingState, instruments, existingExternalIds, firstSeenRow, null);
	}

	/**
	 * Rejects simultaneous NEW parent trade with inline fee and equal child FEE for the same parent.
	 * Adapter must choose either inline fee or standalone FEE — never both.
	 */
	private void applyDuplicateFeeProtection(
			UUID accountId,
			OperationSource source,
			List<OperationImportItem> items
	) {
		Map<String, OperationImportItem> newBySourceId = items.stream()
				.filter(i -> i.getStatus() == ImportItemStatus.NEW)
				.collect(Collectors.toMap(
						OperationImportItem::getSourceOperationId,
						Function.identity(),
						(a, b) -> a,
						LinkedHashMap::new
				));

		Map<String, PortfolioOperation> existingByExternalId = loadParentsReferencedByChildren(
				accountId,
				source,
				items
		);

		for (OperationImportItem child : items) {
			if (child.getStatus() != ImportItemStatus.NEW) {
				continue;
			}
			if (child.getType() != OperationType.FEE) {
				continue;
			}
			String parentId = child.getParentExternalId();
			if (parentId == null || parentId.isBlank()) {
				continue;
			}

			FeeParent parent = resolveFeeParent(parentId, newBySourceId, existingByExternalId);
			if (parent == null) {
				continue;
			}
			if (!isTradeParent(parent.type())) {
				continue;
			}
			if (parent.fee() == null || parent.fee().signum() <= 0) {
				continue;
			}
			if (child.getCurrency() != parent.currency()) {
				continue;
			}
			BigDecimal childAmount = MoneyMath.money(child.getAmount());
			BigDecimal parentFee = MoneyMath.money(parent.fee());
			if (childAmount.compareTo(parentFee) != 0) {
				continue;
			}

			String message = "Duplicate fee representation: parent "
					+ parentId
					+ " already has inline fee " + parentFee
					+ " " + parent.currency()
					+ "; child FEE amount matches. Adapter must choose inline fee OR standalone FEE.";
			child.markError(ImportItemStatus.CONFLICT, ImportErrorCodes.DUPLICATE_FEE_REPRESENTATION, message);
			OperationImportItem parentItem = newBySourceId.get(parentId);
			if (parentItem != null && parentItem.getStatus() == ImportItemStatus.NEW) {
				parentItem.markError(
						ImportItemStatus.CONFLICT,
						ImportErrorCodes.DUPLICATE_FEE_REPRESENTATION,
						message
				);
			}
		}
	}

	private Map<String, PortfolioOperation> loadParentsReferencedByChildren(
			UUID accountId,
			OperationSource source,
			List<OperationImportItem> items
	) {
		Set<String> parentIds = items.stream()
				.filter(i -> i.getStatus() == ImportItemStatus.NEW)
				.filter(i -> i.getType() == OperationType.FEE)
				.map(OperationImportItem::getParentExternalId)
				.filter(Objects::nonNull)
				.filter(s -> !s.isBlank())
				.collect(Collectors.toSet());
		if (parentIds.isEmpty()) {
			return Map.of();
		}
		return operationRepository.findByAccountIdAndSourceAndExternalIdIn(accountId, source, parentIds).stream()
				.collect(Collectors.toMap(PortfolioOperation::getExternalId, Function.identity(), (a, b) -> a));
	}

	private static FeeParent resolveFeeParent(
			String parentId,
			Map<String, OperationImportItem> newBySourceId,
			Map<String, PortfolioOperation> existingByExternalId
	) {
		OperationImportItem inBatch = newBySourceId.get(parentId);
		if (inBatch != null) {
			return new FeeParent(inBatch.getType(), inBatch.getFee(), inBatch.getCurrency());
		}
		PortfolioOperation existing = existingByExternalId.get(parentId);
		if (existing != null) {
			return new FeeParent(existing.getType(), existing.getFee(), existing.getCurrency());
		}
		return null;
	}

	private static boolean isTradeParent(OperationType type) {
		return type == OperationType.BUY || type == OperationType.SELL || type == OperationType.REDEMPTION;
	}

	private record FeeParent(OperationType type, BigDecimal fee, com.evinfraspace.CapitalTracker.common.CurrencyCode currency) {
	}

	private void applyTimelineValidation(
			UUID accountId,
			OpeningPortfolioState openingState,
			OperationImportBatch batch,
			List<OperationImportItem> items
	) {
		List<PortfolioOperation> existing = operationRepository.findAllByAccountIdOrdered(accountId);
		Instant createdAt = Instant.now();

		while (true) {
			List<OperationImportItem> candidates = items.stream()
					.filter(i -> i.getStatus() == ImportItemStatus.NEW)
					.toList();
			if (candidates.isEmpty()) {
				return;
			}

			Map<UUID, OperationImportItem> byProvisionalId = new LinkedHashMap<>();
			List<PortfolioOperation> provisional = new ArrayList<>(candidates.size());
			for (OperationImportItem item : candidates) {
				UUID provisionalId = UUID.randomUUID();
				PortfolioOperation op = toPortfolioOperation(
						provisionalId,
						accountId,
						batch,
						item,
						createdAt
				);
				provisional.add(op);
				byProvisionalId.put(provisionalId, item);
			}

			List<PortfolioOperation> merged = new ArrayList<>(existing.size() + provisional.size());
			merged.addAll(existing);
			merged.addAll(provisional);

			TimelineFailure failure = timelineValidator.findFirstFailure(openingState, merged);
			if (failure == null) {
				return;
			}
			int conflictBefore = (int) items.stream().filter(i -> i.getStatus() == ImportItemStatus.CONFLICT).count();
			attributeTimelineFailure(failure, byProvisionalId, provisional);
			int conflictAfter = (int) items.stream().filter(i -> i.getStatus() == ImportItemStatus.CONFLICT).count();
			if (conflictAfter <= conflictBefore) {
				return;
			}
		}
	}

	private void attributeTimelineFailure(
			TimelineFailure failure,
			Map<UUID, OperationImportItem> byOperationId,
			List<PortfolioOperation> provisionalOps
	) {
		PortfolioOperation failing = failure.failingOperation();
		OperationImportItem causingItem = byOperationId.get(failing.getId());
		boolean subsequentExisting = causingItem == null;

		String code;
		String message;
		if (failure.kind() == TimelineFailureKind.CASH) {
			code = subsequentExisting ? ImportErrorCodes.TIMELINE_VIOLATION : ImportErrorCodes.INSUFFICIENT_CASH;
			message = buildCashMessage(failure, subsequentExisting);
		}
		else {
			code = subsequentExisting ? ImportErrorCodes.TIMELINE_VIOLATION : ImportErrorCodes.INSUFFICIENT_POSITION;
			message = buildPositionMessage(failure, subsequentExisting);
		}

		if (causingItem != null) {
			causingItem.markError(ImportItemStatus.CONFLICT, code, message);
		}
		else {
			OperationImportItem attributed = findLastCandidateBefore(provisionalOps, byOperationId, failing);
			if (attributed != null) {
				attributed.markError(
						ImportItemStatus.CONFLICT,
						ImportErrorCodes.TIMELINE_VIOLATION,
						message + "; subsequent existing operation " + failing.getId()
								+ " (type " + failing.getType() + ") at " + failing.getOccurredAt()
				);
			}
			else if (!byOperationId.isEmpty()) {
				byOperationId.values().iterator().next()
						.markError(ImportItemStatus.CONFLICT, ImportErrorCodes.TIMELINE_VIOLATION, message);
			}
		}
	}

	private static OperationImportItem findLastCandidateBefore(
			List<PortfolioOperation> provisionalOps,
			Map<UUID, OperationImportItem> byOperationId,
			PortfolioOperation failing
	) {
		OperationImportItem last = null;
		List<PortfolioOperation> ordered = new ArrayList<>(provisionalOps);
		ordered.sort(PortfolioTimelineValidator.TIMELINE_ORDER);
		for (PortfolioOperation op : ordered) {
			if (PortfolioTimelineValidator.TIMELINE_ORDER.compare(op, failing) < 0) {
				last = byOperationId.get(op.getId());
			}
		}
		return last;
	}

	private static String buildCashMessage(TimelineFailure failure, boolean subsequentExisting) {
		PortfolioOperation op = failure.failingOperation();
		String base = "Insufficient cash in " + failure.currency()
				+ " at " + op.getOccurredAt()
				+ ": required " + failure.required()
				+ ", available " + failure.available()
				+ ", operation type " + op.getType();
		if (subsequentExisting) {
			return base + " (existing subsequent operation " + op.getId() + ")";
		}
		return base;
	}

	private static String buildPositionMessage(TimelineFailure failure, boolean subsequentExisting) {
		PortfolioOperation op = failure.failingOperation();
		String base = "Insufficient position of instrument " + failure.instrumentId()
				+ " at " + op.getOccurredAt()
				+ ": required " + failure.required()
				+ ", available " + failure.available()
				+ ", operation type " + op.getType();
		if (subsequentExisting) {
			return base + " (existing subsequent operation " + op.getId() + ")";
		}
		return base;
	}

	private OperationImportItem buildItem(UUID batchId, int rowNumber, NormalizedImportOperation op) {
		String raw = truncateRaw(op.rawPayload());
		String parent = blankToNull(op.parentSourceOperationId());
		BigDecimal accrued = op.accruedInterest() == null ? BigDecimal.ZERO : op.accruedInterest();
		BigDecimal settlement = op.settlementAmount() == null
				? (op.amount() == null ? BigDecimal.ZERO : op.amount())
				: op.settlementAmount();
		return new OperationImportItem(
				UUID.randomUUID(),
				batchId,
				rowNumber,
				op.sourceOperationId() == null ? "" : op.sourceOperationId().trim(),
				op.sourceOrder(),
				op.occurredAt(),
				op.type(),
				op.instrumentId(),
				op.quantity(),
				op.unitPrice(),
				op.amount(),
				accrued,
				settlement,
				op.fee(),
				op.currency(),
				parent,
				raw,
				ImportItemStatus.INVALID
		);
	}

	private static String blankToNull(String value) {
		if (value == null || value.isBlank()) {
			return null;
		}
		return value.trim();
	}

	private String truncateRaw(String rawPayload) {
		if (rawPayload == null) {
			return null;
		}
		int max = properties.getImport().getMaxRawPayloadLength();
		if (rawPayload.length() <= max) {
			return rawPayload;
		}
		return rawPayload.substring(0, max);
	}

	private Map<UUID, Instrument> loadInstruments(List<NormalizedImportOperation> operations) {
		Set<UUID> ids = operations.stream()
				.map(NormalizedImportOperation::instrumentId)
				.filter(Objects::nonNull)
				.collect(Collectors.toSet());
		if (ids.isEmpty()) {
			return Map.of();
		}
		return instrumentRepository.findAllById(ids).stream()
				.collect(Collectors.toMap(Instrument::getId, Function.identity()));
	}

	private Map<UUID, Instrument> loadInstrumentsFromItems(List<OperationImportItem> items) {
		Set<UUID> ids = items.stream()
				.map(OperationImportItem::getInstrumentId)
				.filter(Objects::nonNull)
				.collect(Collectors.toSet());
		if (ids.isEmpty()) {
			return Map.of();
		}
		return instrumentRepository.findAllById(ids).stream()
				.collect(Collectors.toMap(Instrument::getId, Function.identity()));
	}

	private Set<String> loadExistingExternalIds(
			UUID accountId,
			OperationSource source,
			List<NormalizedImportOperation> operations
	) {
		Set<String> ids = operations.stream()
				.map(NormalizedImportOperation::sourceOperationId)
				.filter(Objects::nonNull)
				.map(String::trim)
				.filter(s -> !s.isEmpty())
				.collect(Collectors.toSet());
		return loadExisting(accountId, source, ids);
	}

	private Set<String> loadExistingExternalIdsFromItems(
			UUID accountId,
			OperationSource source,
			List<OperationImportItem> items
	) {
		Set<String> ids = items.stream()
				.map(OperationImportItem::getSourceOperationId)
				.filter(Objects::nonNull)
				.filter(s -> !s.isBlank())
				.collect(Collectors.toSet());
		return loadExisting(accountId, source, ids);
	}

	private Set<String> loadExisting(UUID accountId, OperationSource source, Set<String> ids) {
		if (ids.isEmpty()) {
			return Set.of();
		}
		return operationRepository.findByAccountIdAndSourceAndExternalIdIn(accountId, source, ids).stream()
				.map(PortfolioOperation::getExternalId)
				.collect(Collectors.toCollection(HashSet::new));
	}

	private static CreateOperationRequest toCreateRequest(
			UUID accountId,
			OperationImportItem item,
			BigDecimal clientSettlementAmount
	) {
		return new CreateOperationRequest(
				accountId,
				item.getInstrumentId(),
				item.getOccurredAt(),
				item.getType(),
				item.getQuantity(),
				item.getUnitPrice(),
				item.getAmount(),
				item.getFee(),
				item.getCurrency(),
				item.getSourceOperationId(),
				null,
				item.getAccruedInterest(),
				clientSettlementAmount
		);
	}

	private PortfolioOperation toPortfolioOperation(
			UUID operationId,
			UUID accountId,
			OperationImportBatch batch,
			OperationImportItem item,
			Instant createdAt
	) {
		CreateOperationRequest request = toCreateRequest(accountId, item, null);
		NormalizedOperationMoney money = OperationMonetaryNormalizer.normalize(request);
		OperationSource source = batch.getSource();
		UUID batchId = batch.getId();

		return new PortfolioOperation(
				operationId,
				accountId,
				item.getInstrumentId(),
				item.getOccurredAt(),
				item.getType(),
				money.quantity(),
				money.unitPrice(),
				money.amount(),
				money.accruedInterest(),
				money.settlementAmount(),
				money.fee(),
				item.getCurrency(),
				item.getSourceOperationId(),
				item.getParentExternalId(),
				source,
				createdAt,
				item.getSourceOrder(),
				batchId
		);
	}

	private static void refreshBatchCounters(OperationImportBatch batch, List<OperationImportItem> items) {
		int neu = 0;
		int dup = 0;
		int invalid = 0;
		int conflict = 0;
		for (OperationImportItem item : items) {
			switch (item.getStatus()) {
				case NEW, IMPORTED -> neu++;
				case DUPLICATE -> dup++;
				case INVALID -> invalid++;
				case CONFLICT -> conflict++;
			}
		}
		if (batch.getStatus() == ImportBatchStatus.CONFIRMED) {
			batch.setNewItems((int) items.stream().filter(i -> i.getStatus() == ImportItemStatus.IMPORTED).count());
			batch.setDuplicateItems(dup);
			batch.setInvalidItems(invalid);
			batch.setConflictItems(conflict);
			batch.setConfirmable(false);
		}
		else {
			batch.refreshCounters(neu, dup, invalid, conflict);
		}
	}

	private ImportBatchResponse toResponse(
			OperationImportBatch batch,
			List<OperationImportItem> items,
			Map<UUID, Instrument> instruments
	) {
		List<ImportBatchResponse.ImportItemResponse> itemResponses = items.stream()
				.map(item -> {
					String ticker = null;
					if (item.getInstrumentId() != null) {
						Instrument instrument = instruments.get(item.getInstrumentId());
						ticker = instrument == null ? null : instrument.getTicker();
					}
					return ImportBatchResponse.ImportItemResponse.from(item, ticker);
				})
				.toList();

		int imported = (int) items.stream().filter(i -> i.getStatus() == ImportItemStatus.IMPORTED).count();
		int skipped = batch.getStatus() == ImportBatchStatus.CONFIRMED ? batch.getDuplicateItems() : 0;

		return new ImportBatchResponse(
				batch.getId(),
				batch.getAccountId(),
				batch.getSource(),
				batch.getStatus(),
				batch.getCreatedAt(),
				batch.getConfirmedAt(),
				batch.getTotalItems(),
				batch.getNewItems(),
				batch.getDuplicateItems(),
				batch.getInvalidItems(),
				batch.getConflictItems(),
				batch.isConfirmable(),
				batch.getErrorCode(),
				batch.getErrorMessage(),
				imported,
				skipped,
				batch.getOpeningSnapshotId(),
				batch.getOpeningSnapshotVersion(),
				itemResponses
		);
	}

	private static String mapOperationError(String code) {
		if (code == null) {
			return ImportErrorCodes.INVALID_OPERATION;
		}
		return switch (code) {
			case "CURRENCY_MISMATCH" -> ImportErrorCodes.INVALID_CURRENCY;
			case "OPERATION_INSTRUMENT_CURRENCY_MISMATCH" -> ImportErrorCodes.OPERATION_INSTRUMENT_CURRENCY_MISMATCH;
			case "OPERATION_SETTLEMENT_AMOUNT_INCONSISTENT" -> ImportErrorCodes.OPERATION_SETTLEMENT_AMOUNT_INCONSISTENT;
			case "OPERATION_ACCRUED_INTEREST_INVALID" -> ImportErrorCodes.OPERATION_ACCRUED_INTEREST_INVALID;
			case "OPERATION_ACCRUED_INTEREST_NOT_ALLOWED" -> ImportErrorCodes.OPERATION_ACCRUED_INTEREST_NOT_ALLOWED;
			case "INSUFFICIENT_CASH" -> ImportErrorCodes.INSUFFICIENT_CASH;
			case "INSUFFICIENT_POSITION" -> ImportErrorCodes.INSUFFICIENT_POSITION;
			case "PORTFOLIO_TIMELINE_VIOLATION" -> ImportErrorCodes.TIMELINE_VIOLATION;
			case "OPERATION_NOT_AFTER_OPENING_SNAPSHOT" -> ImportErrorCodes.OPERATION_NOT_AFTER_OPENING_SNAPSHOT;
			default -> ImportErrorCodes.INVALID_OPERATION;
		};
	}
}
