package com.evinfraspace.CapitalTracker.tinvest.application;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;

import com.evinfraspace.CapitalTracker.common.CurrencyCode;
import com.evinfraspace.CapitalTracker.common.error.DomainExceptions;
import com.evinfraspace.CapitalTracker.config.CapitalTrackerProperties;
import com.evinfraspace.CapitalTracker.operationimport.OperationImportService;
import com.evinfraspace.CapitalTracker.operationimport.dto.ImportBatchResponse;
import com.evinfraspace.CapitalTracker.tinvest.TInvestErrorCodes;
import com.evinfraspace.CapitalTracker.tinvest.application.mapping.TInvestMappingBatchResult;
import com.evinfraspace.CapitalTracker.tinvest.application.mapping.TInvestMappingContext;
import com.evinfraspace.CapitalTracker.tinvest.application.mapping.TInvestMappingStatistics;
import com.evinfraspace.CapitalTracker.tinvest.application.mapping.TInvestOperationMapper;
import com.evinfraspace.CapitalTracker.tinvest.domain.DiscoveryRunStatus;
import com.evinfraspace.CapitalTracker.tinvest.domain.BrokerExternalAccountLink;
import com.evinfraspace.CapitalTracker.tinvest.domain.BrokerExternalAccountLinkRepository;
import com.evinfraspace.CapitalTracker.tinvest.domain.ExternalBrokerSource;
import com.evinfraspace.CapitalTracker.tinvest.domain.ExternalIdentifierType;
import com.evinfraspace.CapitalTracker.tinvest.domain.InstrumentExternalIdentifier;
import com.evinfraspace.CapitalTracker.tinvest.domain.InstrumentExternalIdentifierRepository;
import com.evinfraspace.CapitalTracker.tinvest.domain.TInvestDiscoveredInstrument;
import com.evinfraspace.CapitalTracker.tinvest.domain.TInvestDiscoveredInstrumentRepository;
import com.evinfraspace.CapitalTracker.tinvest.domain.TInvestDiscoveredOperation;
import com.evinfraspace.CapitalTracker.tinvest.domain.TInvestDiscoveredOperationRepository;
import com.evinfraspace.CapitalTracker.tinvest.domain.TInvestDiscoveredTrade;
import com.evinfraspace.CapitalTracker.tinvest.domain.TInvestDiscoveredTradeRepository;
import com.evinfraspace.CapitalTracker.tinvest.domain.TInvestDiscoveryRun;
import com.evinfraspace.CapitalTracker.tinvest.domain.TInvestDiscoveryRunRepository;
import com.evinfraspace.CapitalTracker.tinvest.domain.TInvestMoneyAmount;
import com.evinfraspace.CapitalTracker.tinvest.domain.TInvestOperationData;
import com.evinfraspace.CapitalTracker.tinvest.domain.TInvestTradeData;

/**
 * Application orchestration for mapping one completed discovery run into an import preview.
 */
@Service
public class TInvestImportService {

	private final TInvestDiscoveryRunRepository runRepository;
	private final BrokerExternalAccountLinkRepository accountLinkRepository;
	private final TInvestDiscoveredOperationRepository operationRepository;
	private final TInvestDiscoveredTradeRepository tradeRepository;
	private final TInvestDiscoveredInstrumentRepository discoveredInstrumentRepository;
	private final InstrumentExternalIdentifierRepository identifierRepository;
	private final OperationImportService operationImportService;
	private final CapitalTrackerProperties properties;
	private final TInvestOperationMapper mapper;

	public TInvestImportService(
			TInvestDiscoveryRunRepository runRepository,
			BrokerExternalAccountLinkRepository accountLinkRepository,
			TInvestDiscoveredOperationRepository operationRepository,
			TInvestDiscoveredTradeRepository tradeRepository,
			TInvestDiscoveredInstrumentRepository discoveredInstrumentRepository,
			InstrumentExternalIdentifierRepository identifierRepository,
			OperationImportService operationImportService,
			CapitalTrackerProperties properties
	) {
		this.runRepository = runRepository;
		this.accountLinkRepository = accountLinkRepository;
		this.operationRepository = operationRepository;
		this.tradeRepository = tradeRepository;
		this.discoveredInstrumentRepository = discoveredInstrumentRepository;
		this.identifierRepository = identifierRepository;
		this.operationImportService = operationImportService;
		this.properties = properties;
		this.mapper = new TInvestOperationMapper();
	}

	public TInvestImportPreviewResult previewDiscoveryRun(UUID runId) {
		TInvestDiscoveryRun run = runRepository.findById(runId)
				.orElseThrow(() -> DomainExceptions.notFound("T-Invest discovery run not found: " + runId));
		if (run.getStatus() != DiscoveryRunStatus.COMPLETED) {
			throw DomainExceptions.conflict(
					TInvestErrorCodes.T_INVEST_DISCOVERY_RUN_NOT_COMPLETED,
					"Only a completed T-Invest discovery run can be previewed for import"
			);
		}
		if (run.getInternalAccountId() == null) {
			throw DomainExceptions.conflict(
					TInvestErrorCodes.T_INVEST_ACCOUNT_NOT_LINKED,
					"Discovery run is not linked to an internal broker account"
			);
		}
		BrokerExternalAccountLink accountLink = accountLinkRepository.findBySourceAndExternalAccountId(
						ExternalBrokerSource.T_INVESTMENTS,
						run.getExternalAccountId()
				)
				.orElseThrow(() -> DomainExceptions.conflict(
						TInvestErrorCodes.T_INVEST_ACCOUNT_NOT_LINKED,
						"External T-Invest account is not linked to an internal broker account"
				));
		if (!run.getInternalAccountId().equals(accountLink.getInternalAccountId())) {
			throw DomainExceptions.conflict(
					TInvestErrorCodes.T_INVEST_ACCOUNT_LINK_MISMATCH,
					"Discovery run internal account does not match the current external account link"
			);
		}

		List<TInvestDiscoveredOperation> discovered =
				operationRepository.findByDiscoveryRunIdOrderByRowNumberAsc(runId);
		Map<UUID, List<TInvestDiscoveredTrade>> tradesByOperation = loadTrades(discovered);
		List<TInvestOperationData> operations = discovered.stream()
				.map(operation -> toOperationData(operation, tradesByOperation.getOrDefault(operation.getId(), List.of())))
				.toList();

		Set<String> instrumentUids = discovered.stream()
				.map(TInvestDiscoveredOperation::getInstrumentUid)
				.filter(value -> value != null && !value.isBlank())
				.collect(Collectors.toSet());
		Map<String, UUID> linkedInstruments = loadInstrumentLinks(instrumentUids);
		Map<String, CurrencyCode> instrumentCurrencies = loadInstrumentCurrencies(runId, instrumentUids);
		TInvestMappingContext context = new TInvestMappingContext(
				run.getExternalAccountId(),
				run.getInternalAccountId(),
				linkedInstruments,
				instrumentCurrencies,
				0,
				properties.getImport().getMaxRawPayloadLength()
		);
		TInvestMappingBatchResult mapping = mapper.mapBatch(operations, context);
		TInvestMappingStatistics statistics = mapping.statistics();
		// Partial import is intentional: review/ignored rows stay out of the batch.
		// Child broker fees are ignored (covered by Variant B); canceled ops are ignored.
		boolean completeMapping = !mapping.batch().operations().isEmpty()
				&& statistics.mappingErrors() == 0;
		ImportBatchResponse preview = completeMapping ? operationImportService.preview(mapping.batch()) : null;
		return new TInvestImportPreviewResult(runId, preview, mapping);
	}

	private Map<UUID, List<TInvestDiscoveredTrade>> loadTrades(List<TInvestDiscoveredOperation> operations) {
		if (operations.isEmpty()) {
			return Map.of();
		}
		List<UUID> ids = operations.stream().map(TInvestDiscoveredOperation::getId).toList();
		Map<UUID, List<TInvestDiscoveredTrade>> result = new LinkedHashMap<>();
		for (TInvestDiscoveredTrade trade :
				tradeRepository.findAllByDiscoveredOperationIdInOrderByDiscoveredOperationIdAscSourceIndexAsc(ids)) {
			result.computeIfAbsent(trade.getDiscoveredOperationId(), ignored -> new ArrayList<>()).add(trade);
		}
		return result;
	}

	private Map<String, UUID> loadInstrumentLinks(Set<String> instrumentUids) {
		if (instrumentUids.isEmpty()) {
			return Map.of();
		}
		Map<String, UUID> result = new HashMap<>();
		for (InstrumentExternalIdentifier identifier :
				identifierRepository.findBySourceAndIdentifierTypeAndIdentifierValueIn(
						ExternalBrokerSource.T_INVESTMENTS,
						ExternalIdentifierType.INSTRUMENT_UID,
						instrumentUids
				)) {
			result.put(identifier.getIdentifierValue(), identifier.getInstrumentId());
		}
		return result;
	}

	private Map<String, CurrencyCode> loadInstrumentCurrencies(UUID runId, Set<String> instrumentUids) {
		if (instrumentUids.isEmpty()) {
			return Map.of();
		}
		Map<String, CurrencyCode> result = new HashMap<>();
		for (TInvestDiscoveredInstrument instrument :
				discoveredInstrumentRepository.findByDiscoveryRunIdAndInstrumentUidIn(runId, instrumentUids)) {
			if (CurrencyCode.isSupported(instrument.getCurrency())) {
				result.put(instrument.getInstrumentUid(), CurrencyCode.parse(instrument.getCurrency()));
			}
		}
		return result;
	}

	private static TInvestOperationData toOperationData(
			TInvestDiscoveredOperation operation,
			List<TInvestDiscoveredTrade> trades
	) {
		return new TInvestOperationData(
				operation.getCursor(),
				operation.getApiOperationId(),
				operation.getParentOperationId(),
				operation.getOperationType(),
				operation.getApiOperationTypeCode(),
				operation.getState(),
				operation.getDescription(),
				operation.getOccurredAt(),
				operation.getInstrumentUid(),
				operation.getPositionUid(),
				operation.getFigi(),
				operation.getTicker(),
				operation.getClassCode(),
				money(operation.getPayment(), operation.getPaymentCurrency()),
				money(operation.getPrice(), operation.getPriceCurrency()),
				money(operation.getCommission(), operation.getCommissionCurrency()),
				money(operation.getAccruedInterestAmount(), operation.getAccruedInterestCurrency()),
				operation.getQuantity(),
				operation.getQuantityDone(),
				trades.stream().map(TInvestImportService::toTradeData).toList(),
				operation.getChildOperationCount(),
				operation.getRawPayload(),
				operation.isRawPayloadTruncated()
		);
	}

	private static TInvestTradeData toTradeData(TInvestDiscoveredTrade trade) {
		return new TInvestTradeData(
				trade.getTradeNumber(),
				trade.getOccurredAt(),
				trade.getQuantity(),
				money(trade.getPriceAmount(), trade.getPriceCurrency())
		);
	}

	private static TInvestMoneyAmount money(java.math.BigDecimal value, String currency) {
		return value == null && (currency == null || currency.isBlank())
				? null
				: new TInvestMoneyAmount(value, currency);
	}
}
