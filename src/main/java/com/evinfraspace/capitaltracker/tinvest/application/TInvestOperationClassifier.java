package com.evinfraspace.CapitalTracker.tinvest.application;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;

import com.evinfraspace.CapitalTracker.operation.OperationType;
import com.evinfraspace.CapitalTracker.tinvest.TInvestErrorCodes;
import com.evinfraspace.CapitalTracker.tinvest.domain.InstrumentFetchStatus;
import com.evinfraspace.CapitalTracker.tinvest.domain.MappingStatus;
import com.evinfraspace.CapitalTracker.tinvest.domain.TInvestMoneyAmount;
import com.evinfraspace.CapitalTracker.tinvest.domain.TInvestOperationData;

/**
 * Suggests CapitalTracker operation types for T-Invest discovery.
 * Does not create PortfolioOperation or call OperationImportService.
 * Classification is intentionally conservative: only obvious cash/trade/income/fee/tax
 * cases become {@link MappingStatus#MAPPED_CANDIDATE}, and only when required fields are present.
 */
public final class TInvestOperationClassifier {

	public record ClassificationResult(
			MappingStatus status,
			OperationType suggestedType,
			String message
	) {
	}

	public record InstrumentContext(
			boolean linked,
			InstrumentFetchStatus fetchStatus,
			String fetchErrorCode
	) {
		public static InstrumentContext missingUid() {
			return new InstrumentContext(false, InstrumentFetchStatus.MISSING_UID, TInvestErrorCodes.INSTRUMENT_UID_MISSING);
		}

		public static InstrumentContext linkedOk() {
			return new InstrumentContext(true, InstrumentFetchStatus.FETCHED, null);
		}

		public static InstrumentContext unlinked(InstrumentFetchStatus fetchStatus, String fetchErrorCode) {
			return new InstrumentContext(false, fetchStatus, fetchErrorCode);
		}
	}

	private static final Set<String> ORDINARY_TAX = Set.of(
			"OPERATION_TYPE_TAX",
			"OPERATION_TYPE_BOND_TAX",
			"OPERATION_TYPE_DIVIDEND_TAX",
			"OPERATION_TYPE_BENEFIT_TAX",
			"OPERATION_TYPE_TAX_PROGRESSIVE",
			"OPERATION_TYPE_BOND_TAX_PROGRESSIVE",
			"OPERATION_TYPE_DIVIDEND_TAX_PROGRESSIVE",
			"OPERATION_TYPE_BENEFIT_TAX_PROGRESSIVE"
	);

	private static final Set<String> ORDINARY_FEE = Set.of(
			"OPERATION_TYPE_SERVICE_FEE",
			"OPERATION_TYPE_BROKER_FEE",
			"OPERATION_TYPE_SUCCESS_FEE",
			"OPERATION_TYPE_TRACK_MFEE",
			"OPERATION_TYPE_TRACK_PFEE",
			"OPERATION_TYPE_CASH_FEE",
			"OPERATION_TYPE_OUT_FEE",
			"OPERATION_TYPE_OUT_STAMP_DUTY",
			"OPERATION_TYPE_ADVICE_FEE",
			"OPERATION_TYPE_OTHER_FEE",
			"OPERATION_TYPE_OVER_COM"
	);

	private TInvestOperationClassifier() {
	}

	public static ClassificationResult classify(TInvestOperationData operation, boolean instrumentLinked) {
		InstrumentFetchStatus fetch = instrumentLinked ? InstrumentFetchStatus.FETCHED : InstrumentFetchStatus.NOT_REQUESTED;
		return classify(operation, new InstrumentContext(instrumentLinked, fetch, null));
	}

	public static ClassificationResult classify(TInvestOperationData operation, InstrumentContext instrument) {
		Objects.requireNonNull(operation, "operation");
		Objects.requireNonNull(instrument, "instrument");

		List<String> reviewReasons = new ArrayList<>();

		if (currenciesMismatch(operation)) {
			reviewReasons.add("currency mismatch between payment/price/commission/accruedInterest");
		}
		if (operation.childOperationsCount() > 0) {
			reviewReasons.add("has child operations");
		}
		if (operation.trades() != null && operation.trades().size() > 1) {
			reviewReasons.add("multiple trades with ambiguous aggregate amount");
		}

		String type = normalize(operation.operationType());
		if (type == null || type.isBlank() || "OPERATION_TYPE_UNSPECIFIED".equals(type)) {
			return new ClassificationResult(MappingStatus.INVALID_DATA, null, "missing or unspecified operation type");
		}
		if ("UNRECOGNIZED".equals(type) || type.endsWith("_UNRECOGNIZED")) {
			return new ClassificationResult(MappingStatus.REQUIRES_REVIEW, null, "UNRECOGNIZED operation type requires review");
		}

		if (instrument.fetchStatus() == InstrumentFetchStatus.FAILED) {
			reviewReasons.add("instrument fetch failed"
					+ (instrument.fetchErrorCode() == null ? "" : ": " + instrument.fetchErrorCode()));
		}

		boolean needsInstrument = needsInstrument(type);
		if (needsInstrument && (operation.instrumentUid() == null || operation.instrumentUid().isBlank())) {
			return new ClassificationResult(
					MappingStatus.UNRESOLVED_INSTRUMENT,
					null,
					"instrument UID required but missing"
			);
		}
		if (needsInstrument && !instrument.linked()) {
			return new ClassificationResult(
					MappingStatus.UNRESOLVED_INSTRUMENT,
					null,
					instrument.fetchStatus() == InstrumentFetchStatus.FAILED
							? "instrument UID is not linked; instrument fetch also failed"
							: "instrument UID is not linked to an internal Instrument"
			);
		}

		return switch (type) {
			case "OPERATION_TYPE_INPUT" -> cashCandidate(OperationType.DEPOSIT, operation, reviewReasons, "cash input");
			case "OPERATION_TYPE_OUTPUT" ->
					cashCandidate(OperationType.WITHDRAWAL, operation, reviewReasons, "cash output");
			case "OPERATION_TYPE_OUTPUT_PENALTY" ->
					review(OperationType.WITHDRAWAL, "output penalty requires review until real fixtures are validated", reviewReasons);
			case "OPERATION_TYPE_INPUT_SWIFT", "OPERATION_TYPE_OUTPUT_SWIFT",
					"OPERATION_TYPE_INPUT_ACQUIRING", "OPERATION_TYPE_OUTPUT_ACQUIRING",
					"OPERATION_TYPE_INP_MULTI", "OPERATION_TYPE_OUT_MULTI" ->
					review(null, "SWIFT/acquiring/card multi cash movement requires review", reviewReasons);
			case "OPERATION_TYPE_BUY" ->
					tradeCandidate(OperationType.BUY, operation, reviewReasons, "buy");
			case "OPERATION_TYPE_SELL" ->
					tradeCandidate(OperationType.SELL, operation, reviewReasons, "sell");
			case "OPERATION_TYPE_BUY_CARD" ->
					review(OperationType.BUY, "buy card operation requires review until real fixtures are validated", reviewReasons);
			case "OPERATION_TYPE_SELL_CARD" ->
					review(OperationType.SELL, "sell card operation requires review until real fixtures are validated", reviewReasons);
			case "OPERATION_TYPE_DIVIDEND" ->
					incomeCandidate(OperationType.DIVIDEND, operation, reviewReasons, "dividend");
			case "OPERATION_TYPE_DIV_EXT" ->
					review(OperationType.DIVIDEND, "extended dividend (DIV_EXT) requires review", reviewReasons);
			case "OPERATION_TYPE_DIVIDEND_TRANSFER" ->
					review(OperationType.DIVIDEND, "transfer dividend requires review", reviewReasons);
			case "OPERATION_TYPE_COUPON" ->
					incomeCandidate(OperationType.COUPON, operation, reviewReasons, "coupon");
			case "OPERATION_TYPE_BOND_REPAYMENT_FULL" ->
					bondFullRepayment(operation, reviewReasons);
			case "OPERATION_TYPE_BOND_REPAYMENT" ->
					review(OperationType.REDEMPTION, "partial bond repayment requires review", reviewReasons);
			default -> classifyTaxFeeOrSpecial(type, operation, reviewReasons);
		};
	}

	private static ClassificationResult classifyTaxFeeOrSpecial(
			String type,
			TInvestOperationData operation,
			List<String> reviewReasons
	) {
		if (ORDINARY_TAX.contains(type)) {
			if (!hasPaymentAmount(operation)) {
				return new ClassificationResult(MappingStatus.INVALID_DATA, OperationType.TAX, "tax debit missing payment amount");
			}
			return candidateOrReview(OperationType.TAX, reviewReasons, "ordinary tax debit");
		}
		if (type.contains("TAX_REPO") && type.contains("REFUND")
				|| "OPERATION_TYPE_TAX_REPO_REFUND".equals(type)
				|| "OPERATION_TYPE_TAX_REPO_REFUND_PROGRESSIVE".equals(type)
				|| type.contains("TAX_REFUND")
				|| type.endsWith("_TAX_REFUND")) {
			return review(null, "tax refund is not CapitalTracker TAX debit; requires review", reviewReasons);
		}
		if ("OPERATION_TYPE_TAX_CORRECTION".equals(type)
				|| "OPERATION_TYPE_TAX_CORRECTION_PROGRESSIVE".equals(type)
				|| "OPERATION_TYPE_TAX_CORRECTION_COUPON".equals(type)
				|| type.contains("TAX_CORRECTION")) {
			return review(OperationType.TAX, "tax correction requires review", reviewReasons);
		}
		if (type.contains("TAX_REPO") || type.contains("TAX")) {
			return review(null, "non-ordinary tax operation requires review", reviewReasons);
		}
		if (ORDINARY_FEE.contains(type)) {
			if (!hasPaymentAmount(operation) && !hasCommissionAmount(operation)) {
				return new ClassificationResult(MappingStatus.INVALID_DATA, OperationType.FEE, "fee missing payment/commission amount");
			}
			return candidateOrReview(OperationType.FEE, reviewReasons, "ordinary fee");
		}
		if ("OPERATION_TYPE_MARGIN_FEE".equals(type)) {
			return review(OperationType.FEE, "margin fee requires review", reviewReasons);
		}
		if ("OPERATION_TYPE_INPUT_SECURITIES".equals(type) || "OPERATION_TYPE_OUTPUT_SECURITIES".equals(type)) {
			return review(null, "securities input/output requires review", reviewReasons);
		}
		if ("OPERATION_TYPE_BUY_MARGIN".equals(type) || "OPERATION_TYPE_SELL_MARGIN".equals(type)
				|| "OPERATION_TYPE_ACCRUING_VARMARGIN".equals(type)
				|| "OPERATION_TYPE_WRITING_OFF_VARMARGIN".equals(type)) {
			return review(null, "margin / variation margin requires review", reviewReasons);
		}
		if ("OPERATION_TYPE_OPTION_EXPIRATION".equals(type) || "OPERATION_TYPE_FUTURE_EXPIRATION".equals(type)
				|| "OPERATION_TYPE_DELIVERY_BUY".equals(type) || "OPERATION_TYPE_DELIVERY_SELL".equals(type)
				|| type.contains("OPTION") || type.contains("FUTURE") || type.contains("REPO")) {
			return review(null, "futures/options/repo/expiration requires review", reviewReasons);
		}
		if ("OPERATION_TYPE_OTHER".equals(type)) {
			return new ClassificationResult(MappingStatus.UNSUPPORTED, null, "OPERATION_TYPE_OTHER is not mapped");
		}
		return new ClassificationResult(MappingStatus.UNSUPPORTED, null, "unsupported or unknown operation type: " + type);
	}

	private static ClassificationResult cashCandidate(
			OperationType suggested,
			TInvestOperationData operation,
			List<String> reviewReasons,
			String baseMessage
	) {
		if (!hasPaymentAmount(operation)) {
			return new ClassificationResult(MappingStatus.INVALID_DATA, suggested, baseMessage + "; missing payment amount");
		}
		return candidateOrReview(suggested, reviewReasons, baseMessage);
	}

	private static ClassificationResult tradeCandidate(
			OperationType suggested,
			TInvestOperationData operation,
			List<String> reviewReasons,
			String baseMessage
	) {
		boolean hasQty = hasQuantity(operation);
		boolean hasPayment = hasPaymentAmount(operation);
		boolean hasPrice = hasPriceAmount(operation);
		if (!hasQty || (!hasPayment && !hasPrice)) {
			return new ClassificationResult(
					MappingStatus.INVALID_DATA,
					suggested,
					baseMessage + "; missing quantity and/or payment/price"
			);
		}
		String message = baseMessage;
		if (operation.trades() == null || operation.trades().isEmpty()) {
			message = baseMessage + "; no trades in API payload (allowed, diagnostic only)";
		}
		return candidateOrReview(suggested, reviewReasons, message);
	}

	private static ClassificationResult incomeCandidate(
			OperationType suggested,
			TInvestOperationData operation,
			List<String> reviewReasons,
			String baseMessage
	) {
		if (!hasPaymentAmount(operation)) {
			return new ClassificationResult(MappingStatus.INVALID_DATA, suggested, baseMessage + "; missing payment amount");
		}
		return candidateOrReview(suggested, reviewReasons, baseMessage);
	}

	private static ClassificationResult bondFullRepayment(TInvestOperationData operation, List<String> reviewReasons) {
		if (!hasPaymentAmount(operation) || !hasQuantity(operation)) {
			return review(OperationType.REDEMPTION, "full bond repayment lacks payment/quantity; requires review", reviewReasons);
		}
		return candidateOrReview(OperationType.REDEMPTION, reviewReasons, "full bond repayment");
	}

	private static ClassificationResult candidateOrReview(
			OperationType suggested,
			List<String> reviewReasons,
			String baseMessage
	) {
		if (!reviewReasons.isEmpty()) {
			return review(suggested, baseMessage + "; " + String.join("; ", reviewReasons), reviewReasons);
		}
		return new ClassificationResult(MappingStatus.MAPPED_CANDIDATE, suggested, baseMessage);
	}

	private static ClassificationResult review(OperationType suggested, String message, List<String> reviewReasons) {
		String full = reviewReasons.isEmpty() ? message : message;
		return new ClassificationResult(MappingStatus.REQUIRES_REVIEW, suggested, full);
	}

	private static boolean needsInstrument(String type) {
		return switch (type) {
			case "OPERATION_TYPE_BUY", "OPERATION_TYPE_BUY_CARD", "OPERATION_TYPE_SELL", "OPERATION_TYPE_SELL_CARD",
					"OPERATION_TYPE_DIVIDEND", "OPERATION_TYPE_DIV_EXT", "OPERATION_TYPE_DIVIDEND_TRANSFER",
					"OPERATION_TYPE_COUPON", "OPERATION_TYPE_BOND_REPAYMENT", "OPERATION_TYPE_BOND_REPAYMENT_FULL",
					"OPERATION_TYPE_BUY_MARGIN", "OPERATION_TYPE_SELL_MARGIN",
					"OPERATION_TYPE_INPUT_SECURITIES", "OPERATION_TYPE_OUTPUT_SECURITIES",
					"OPERATION_TYPE_OPTION_EXPIRATION", "OPERATION_TYPE_FUTURE_EXPIRATION",
					"OPERATION_TYPE_DELIVERY_BUY", "OPERATION_TYPE_DELIVERY_SELL" -> true;
			default -> false;
		};
	}

	private static boolean currenciesMismatch(TInvestOperationData operation) {
		List<String> present = new ArrayList<>();
		addCurrency(present, operation.payment());
		addCurrency(present, operation.price());
		addCurrency(present, operation.commission());
		addCurrency(present, operation.accruedInterest());
		if (present.size() <= 1) {
			return false;
		}
		String first = present.getFirst();
		return present.stream().anyMatch(c -> !first.equalsIgnoreCase(c));
	}

	private static void addCurrency(List<String> present, TInvestMoneyAmount amount) {
		String currency = currencyOf(amount);
		if (currency != null) {
			present.add(currency);
		}
	}

	private static String currencyOf(TInvestMoneyAmount amount) {
		if (amount == null || amount.currency() == null || amount.currency().isBlank()) {
			return null;
		}
		return amount.currency().trim().toUpperCase(Locale.ROOT);
	}

	private static boolean hasPaymentAmount(TInvestOperationData operation) {
		return operation.payment() != null && operation.payment().value() != null;
	}

	private static boolean hasCommissionAmount(TInvestOperationData operation) {
		return operation.commission() != null && operation.commission().value() != null;
	}

	private static boolean hasPriceAmount(TInvestOperationData operation) {
		return operation.price() != null && operation.price().value() != null;
	}

	private static boolean hasQuantity(TInvestOperationData operation) {
		BigDecimal qty = operation.quantityDone() != null ? operation.quantityDone() : operation.quantity();
		return qty != null;
	}

	private static String normalize(String type) {
		if (type == null) {
			return null;
		}
		return type.trim().toUpperCase(Locale.ROOT);
	}
}
