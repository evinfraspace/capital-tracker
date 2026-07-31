package com.evinfraspace.CapitalTracker.tinvest.application.mapping;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import com.evinfraspace.CapitalTracker.common.CurrencyCode;
import com.evinfraspace.CapitalTracker.common.MoneyMath;
import com.evinfraspace.CapitalTracker.operation.OperationSource;
import com.evinfraspace.CapitalTracker.operation.OperationType;
import com.evinfraspace.CapitalTracker.operation.OperationValidator;
import com.evinfraspace.CapitalTracker.operationimport.NormalizedImportBatch;
import com.evinfraspace.CapitalTracker.operationimport.NormalizedImportOperation;
import com.evinfraspace.CapitalTracker.tinvest.application.TInvestOperationClassifier;
import com.evinfraspace.CapitalTracker.tinvest.application.TInvestProvisionalFingerprint;
import com.evinfraspace.CapitalTracker.tinvest.domain.InstrumentFetchStatus;
import com.evinfraspace.CapitalTracker.tinvest.domain.MappingStatus;
import com.evinfraspace.CapitalTracker.tinvest.domain.TInvestMoneyAmount;
import com.evinfraspace.CapitalTracker.tinvest.domain.TInvestOperationData;
import com.evinfraspace.CapitalTracker.tinvest.domain.TInvestTradeData;

/**
 * Anti-corruption mapper from persisted T-Invest evidence to the broker-neutral import contract.
 * This class is stateless and performs no I/O.
 */
public final class TInvestOperationMapper {

	private static final String SOURCE_ID_PREFIX = "ti:v1:";

	public TInvestMappingResult map(
			TInvestOperationData operation,
			TInvestMappingContext context,
			int sourceOrder
	) {
		if (operation == null) {
			return new TInvestMappingResult.MappingError(null, "OPERATION_MISSING", "Operation is required");
		}
		if (context == null) {
			return new TInvestMappingResult.MappingError(null, "CONTEXT_MISSING", "Mapping context is required");
		}
		if (context.externalAccountId() == null || context.externalAccountId().isBlank()) {
			return error(null, "EXTERNAL_ACCOUNT_ID_MISSING", "external account ID is required");
		}
		String sourceId = sourceOperationId(context.externalAccountId(), operation);
		if (sourceOrder < 0) {
			return error(sourceId, "SOURCE_ORDER_INVALID", "sourceOrder must be non-negative");
		}
		if (operation.occurredAt() == null) {
			return error(sourceId, "OCCURRED_AT_MISSING", "operation timestamp is required");
		}

		String state = normalize(operation.state());
		if ("OPERATION_STATE_CANCELED".equals(state) || "CANCELED".equals(state)) {
			return new TInvestMappingResult.Ignored(sourceId, "operation is canceled");
		}
		if ("OPERATION_STATE_PROGRESS".equals(state) || "PROGRESS".equals(state)) {
			return review(sourceId, null, "operation is still in progress");
		}
		if (!"OPERATION_STATE_EXECUTED".equals(state) && !"EXECUTED".equals(state)) {
			return error(sourceId, "OPERATION_STATE_INVALID", "operation state is missing or unspecified");
		}

		// Child BROKER_FEE rows duplicate parent.commission; parent maps Variant B FEE instead.
		if (isChildBrokerFee(operation)) {
			return new TInvestMappingResult.Ignored(
					sourceId,
					"broker fee covered by parent trade commission (Variant B)"
			);
		}

		UUID instrumentId = context.instrumentId(operation.instrumentUid());
		TInvestOperationClassifier.InstrumentContext instrumentContext = instrumentId == null
				? TInvestOperationClassifier.InstrumentContext.unlinked(InstrumentFetchStatus.NOT_REQUESTED, null)
				: TInvestOperationClassifier.InstrumentContext.linkedOk();
		TInvestOperationClassifier.ClassificationResult classification =
				TInvestOperationClassifier.classify(operation, instrumentContext);

		if (classification.status() == MappingStatus.REQUIRES_REVIEW
				|| classification.status() == MappingStatus.UNRESOLVED_INSTRUMENT) {
			return review(sourceId, classification.suggestedType(), classification.message());
		}
		if (classification.status() == MappingStatus.UNSUPPORTED) {
			return new TInvestMappingResult.Ignored(sourceId, classification.message());
		}
		if (classification.status() == MappingStatus.INVALID_DATA) {
			return error(sourceId, "INVALID_DATA", classification.message());
		}

		OperationType type = classification.suggestedType();
		if (type == null) {
			return error(sourceId, "TYPE_MISSING", "classifier did not provide an operation type");
		}
		if (type == OperationType.REDEMPTION) {
			return review(sourceId, type, "full redemption mapping requires a validated production fixture");
		}

		CurrencyResolution currencyResolution = resolveCurrency(operation);
		if (currencyResolution.error() != null) {
			return error(sourceId, "UNSUPPORTED_CURRENCY", currencyResolution.error());
		}
		CurrencyCode currency = currencyResolution.currency();
		CurrencyCode instrumentCurrency = context.instrumentCurrency(operation.instrumentUid());
		if (instrumentCurrency != null && currency != instrumentCurrency) {
			return review(sourceId, type,
					"operation currency " + currency + " differs from linked instrument currency " + instrumentCurrency);
		}

		try {
			if (type == OperationType.BUY || type == OperationType.SELL) {
				String reconciliationIssue = tradeReconciliationIssue(operation, type);
				if (reconciliationIssue != null) {
					return review(sourceId, type, reconciliationIssue);
				}
			}
			NormalizedImportOperation parent = mapParent(
					operation, context, sourceOrder, sourceId, type, instrumentId, currency
			);
			List<NormalizedImportOperation> rows = new ArrayList<>();
			rows.add(parent);
			if ((type == OperationType.BUY || type == OperationType.SELL) && hasNonZero(operation.commission())) {
				rows.add(mapCommission(operation, sourceOrder, sourceId, currency, parent.rawPayload()));
			}
			return new TInvestMappingResult.Mapped(sourceId, rows);
		}
		catch (IllegalArgumentException ex) {
			return error(sourceId, "INVALID_MONETARY_DATA", ex.getMessage());
		}
	}

	public TInvestMappingBatchResult mapBatch(
			List<TInvestOperationData> operations,
			TInvestMappingContext context
	) {
		List<TInvestOperationData> source = operations == null ? List.of() : List.copyOf(operations);
		List<TInvestMappingResult> results = new ArrayList<>(source.size());
		List<NormalizedImportOperation> rows = new ArrayList<>();
		Map<OperationType, Integer> mappedByType = new EnumMap<>(OperationType.class);
		Map<String, Integer> reviewReasons = new HashMap<>();
		Map<String, Integer> errorCodes = new HashMap<>();
		int mapped = 0;
		int requiresReview = 0;
		int ignored = 0;
		int mappingErrors = 0;

		for (int index = 0; index < source.size(); index++) {
			TInvestMappingResult result = map(source.get(index), context, context.sourceOrderBase() + index);
			results.add(result);
			if (result instanceof TInvestMappingResult.Mapped success) {
				mapped++;
				rows.addAll(success.operations());
				for (NormalizedImportOperation row : success.operations()) {
					mappedByType.merge(row.type(), 1, Integer::sum);
				}
			}
			else if (result instanceof TInvestMappingResult.RequiresReview review) {
				requiresReview++;
				reviewReasons.merge(review.reason(), 1, Integer::sum);
			}
			else if (result instanceof TInvestMappingResult.Ignored) {
				ignored++;
			}
			else if (result instanceof TInvestMappingResult.MappingError mappingError) {
				mappingErrors++;
				errorCodes.merge(mappingError.code(), 1, Integer::sum);
			}
		}

		NormalizedImportBatch batch = new NormalizedImportBatch(
				context.internalAccountId(),
				OperationSource.T_INVESTMENTS,
				List.copyOf(rows)
		);
		TInvestMappingStatistics statistics = new TInvestMappingStatistics(
				source.size(),
				rows.size(),
				mapped,
				requiresReview,
				ignored,
				mappingErrors,
				mappedByType,
				reviewReasons,
				errorCodes
		);
		return new TInvestMappingBatchResult(results, batch, statistics);
	}

	private static NormalizedImportOperation mapParent(
			TInvestOperationData operation,
			TInvestMappingContext context,
			int sourceOrder,
			String sourceId,
			OperationType type,
			UUID instrumentId,
			CurrencyCode currency
	) {
		BigDecimal quantity = null;
		BigDecimal unitPrice = null;
		BigDecimal amount = null;
		BigDecimal accruedInterest = null;

		if (type == OperationType.BUY || type == OperationType.SELL) {
			quantity = positiveQuantity(operation);
			unitPrice = positivePrice(operation);
			accruedInterest = absoluteOrZero(operation.accruedInterest());
		}
		else {
			amount = absoluteRequired(type == OperationType.FEE
					? firstNonZero(operation.payment(), operation.commission())
					: operation.payment(), "payment");
		}

		if (OperationValidator.requiresInstrument(type) && instrumentId == null) {
			throw new IllegalArgumentException("linked instrument is required");
		}
		return new NormalizedImportOperation(
				sourceId,
				sourceOrder,
				operation.occurredAt(),
				type,
				instrumentId,
				quantity,
				unitPrice,
				amount,
				MoneyMath.zeroMoney(),
				currency,
				truncate(operation.diagnosticPayload(), context.maxRawPayloadLength()),
				accruedInterest,
				null,
				null
		);
	}

	private static NormalizedImportOperation mapCommission(
			TInvestOperationData operation,
			int sourceOrder,
			String parentSourceId,
			CurrencyCode currency,
			String rawPayload
	) {
		return new NormalizedImportOperation(
				parentSourceId + ":fee",
				sourceOrder,
				operation.occurredAt(),
				OperationType.FEE,
				null,
				null,
				null,
				absoluteRequired(operation.commission(), "commission"),
				MoneyMath.zeroMoney(),
				currency,
				rawPayload,
				null,
				null,
				parentSourceId
		);
	}

	private static BigDecimal positiveQuantity(TInvestOperationData operation) {
		BigDecimal candidate = operation.quantityDone();
		if (candidate == null || candidate.signum() <= 0) {
			candidate = operation.quantity();
		}
		if (candidate == null || candidate.signum() <= 0) {
			throw new IllegalArgumentException("quantity must be positive");
		}
		return candidate;
	}

	private static BigDecimal positivePrice(TInvestOperationData operation) {
		TInvestMoneyAmount candidate = operation.price();
		if ((candidate == null || candidate.value() == null || candidate.value().signum() <= 0)
				&& operation.trades() != null && operation.trades().size() == 1) {
			TInvestTradeData trade = operation.trades().getFirst();
			candidate = trade == null ? null : trade.price();
		}
		BigDecimal value = candidate == null ? null : candidate.value();
		if (value == null || value.signum() <= 0) {
			throw new IllegalArgumentException("unit price must be positive");
		}
		return value;
	}

	private static String tradeReconciliationIssue(TInvestOperationData operation, OperationType type) {
		if (!hasNonZero(operation.payment())) {
			return "trade payment is required for financial reconciliation";
		}
		BigDecimal quantity = MoneyMath.quantity(positiveQuantity(operation));
		BigDecimal unitPrice = MoneyMath.price(positivePrice(operation));
		String tradeIssue = verifyTradesAgainstAggregates(operation, quantity, unitPrice);
		if (tradeIssue != null) {
			return tradeIssue;
		}

		BigDecimal notional = MoneyMath.multiplyMoney(quantity, unitPrice);
		BigDecimal accrued = MoneyMath.money(absoluteOrZero(operation.accruedInterest()));
		BigDecimal commission = MoneyMath.money(
				hasNonZero(operation.commission()) ? operation.commission().value().abs() : BigDecimal.ZERO
		);
		BigDecimal settlement = MoneyMath.money(notional.add(accrued));
		// Live T-Invest payment is often settlement-only (commission separate / Variant B FEE).
		// Some payloads include commission in payment (cash-inclusive). Accept either.
		BigDecimal cashInclusive = type == OperationType.BUY
				? MoneyMath.money(settlement.add(commission))
				: MoneyMath.money(settlement.subtract(commission));
		if (cashInclusive.signum() < 0) {
			return "expected cash-inclusive payment is negative from quantity, price, accrued interest and commission";
		}
		BigDecimal actualPayment = MoneyMath.money(operation.payment().value().abs());
		boolean matchesSettlement = actualPayment.compareTo(settlement) == 0;
		boolean matchesCashInclusive = actualPayment.compareTo(cashInclusive) == 0;
		if (!matchesSettlement && !matchesCashInclusive) {
			return "payment " + actualPayment
					+ " does not match settlement " + settlement
					+ " or cash-inclusive " + cashInclusive
					+ " from quantity, price, accrued interest and commission";
		}
		return null;
	}

	/**
	 * Parent quantity/price are authoritative. Trades are evidence: quantities must sum to the
	 * parent quantity; trade notional must money-match parent notional. Per-leg price equality
	 * is not required (API often rounds parent vs trade prices differently).
	 */
	private static String verifyTradesAgainstAggregates(
			TInvestOperationData operation,
			BigDecimal quantity,
			BigDecimal unitPrice
	) {
		if (operation.trades() == null || operation.trades().isEmpty()) {
			return null;
		}
		BigDecimal tradeQtySum = BigDecimal.ZERO;
		BigDecimal tradeNotional = BigDecimal.ZERO;
		for (TInvestTradeData trade : operation.trades()) {
			if (trade == null || trade.quantity() == null || trade.quantity().signum() <= 0) {
				return "trade has invalid quantity";
			}
			if (trade.price() == null || trade.price().value() == null || trade.price().value().signum() <= 0) {
				return "trade has invalid price";
			}
			BigDecimal tradeQty = MoneyMath.quantity(trade.quantity());
			BigDecimal tradePrice = MoneyMath.price(trade.price().value());
			tradeQtySum = tradeQtySum.add(tradeQty);
			tradeNotional = tradeNotional.add(MoneyMath.multiplyMoney(tradeQty, tradePrice));
		}
		if (MoneyMath.quantity(tradeQtySum).compareTo(quantity) != 0) {
			return "operation quantity differs from sum of trade quantities";
		}
		BigDecimal parentNotional = MoneyMath.multiplyMoney(quantity, unitPrice);
		if (MoneyMath.money(tradeNotional).compareTo(parentNotional) != 0) {
			return "operation notional differs from sum of trade notionals";
		}
		return null;
	}

	private static boolean isChildBrokerFee(TInvestOperationData operation) {
		if (operation.parentOperationId() == null || operation.parentOperationId().isBlank()) {
			return false;
		}
		String type = normalize(operation.operationType());
		return "OPERATION_TYPE_BROKER_FEE".equals(type)
				|| "OPERATION_TYPE_SERVICE_FEE".equals(type)
				|| "OPERATION_TYPE_SUCCESS_FEE".equals(type)
				|| "OPERATION_TYPE_OTHER_FEE".equals(type)
				|| "OPERATION_TYPE_OVER_COM".equals(type);
	}

	private static BigDecimal absoluteRequired(TInvestMoneyAmount money, String field) {
		if (money == null || money.value() == null || money.value().signum() == 0) {
			throw new IllegalArgumentException(field + " amount is required and must be non-zero");
		}
		return money.value().abs();
	}

	private static BigDecimal absoluteOrZero(TInvestMoneyAmount money) {
		return money == null || money.value() == null ? MoneyMath.zeroMoney() : money.value().abs();
	}

	private static TInvestMoneyAmount firstNonZero(TInvestMoneyAmount first, TInvestMoneyAmount second) {
		return hasNonZero(first) ? first : second;
	}

	private static boolean hasNonZero(TInvestMoneyAmount money) {
		return money != null && money.value() != null && money.value().signum() != 0;
	}

	private static CurrencyResolution resolveCurrency(TInvestOperationData operation) {
		String raw = firstCurrency(operation.payment(), operation.price(), operation.commission(), operation.accruedInterest());
		if (!CurrencyCode.isSupported(raw)) {
			return new CurrencyResolution(null, "unsupported or missing currency: " + raw);
		}
		return new CurrencyResolution(CurrencyCode.parse(raw), null);
	}

	private static String firstCurrency(TInvestMoneyAmount... amounts) {
		for (TInvestMoneyAmount amount : amounts) {
			if (amount != null && amount.currency() != null && !amount.currency().isBlank()) {
				return amount.currency();
			}
		}
		return null;
	}

	private static String sourceOperationId(String externalAccountId, TInvestOperationData operation) {
		return SOURCE_ID_PREFIX + TInvestProvisionalFingerprint.compute(externalAccountId, operation);
	}

	private static String truncate(String value, int maxLength) {
		if (value == null || maxLength == 0) {
			return null;
		}
		return value.length() <= maxLength ? value : value.substring(0, maxLength);
	}

	private static String normalize(String value) {
		return value == null ? null : value.trim().toUpperCase(Locale.ROOT);
	}

	private static TInvestMappingResult.RequiresReview review(
			String sourceId,
			OperationType suggestedType,
			String reason
	) {
		return new TInvestMappingResult.RequiresReview(sourceId, suggestedType, reason);
	}

	private static TInvestMappingResult.MappingError error(String sourceId, String code, String message) {
		return new TInvestMappingResult.MappingError(sourceId, code, message);
	}

	private record CurrencyResolution(CurrencyCode currency, String error) {
	}
}
