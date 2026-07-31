package com.evinfraspace.CapitalTracker.tinvest.application;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.evinfraspace.CapitalTracker.operation.OperationType;
import com.evinfraspace.CapitalTracker.tinvest.domain.MappingStatus;
import com.evinfraspace.CapitalTracker.tinvest.domain.TInvestMoneyAmount;
import com.evinfraspace.CapitalTracker.tinvest.domain.TInvestOperationData;
import com.evinfraspace.CapitalTracker.tinvest.domain.TInvestTradeData;

class TInvestOperationClassifierTest {

	@Test
	void inputMapsToDeposit() {
		var result = TInvestOperationClassifier.classify(op("OPERATION_TYPE_INPUT", null), true);
		assertThat(result.status()).isEqualTo(MappingStatus.MAPPED_CANDIDATE);
		assertThat(result.suggestedType()).isEqualTo(OperationType.DEPOSIT);
	}

	@Test
	void outputMapsToWithdrawal() {
		var result = TInvestOperationClassifier.classify(op("OPERATION_TYPE_OUTPUT", null), true);
		assertThat(result.suggestedType()).isEqualTo(OperationType.WITHDRAWAL);
	}

	@Test
	void buyMapsToBuy() {
		var result = TInvestOperationClassifier.classify(trade("OPERATION_TYPE_BUY", "uid-1"), true);
		assertThat(result.suggestedType()).isEqualTo(OperationType.BUY);
		assertThat(result.status()).isEqualTo(MappingStatus.MAPPED_CANDIDATE);
	}

	@Test
	void sellMapsToSell() {
		var result = TInvestOperationClassifier.classify(trade("OPERATION_TYPE_SELL", "uid-1"), true);
		assertThat(result.suggestedType()).isEqualTo(OperationType.SELL);
	}

	@Test
	void dividendMaps() {
		assertThat(TInvestOperationClassifier.classify(op("OPERATION_TYPE_DIVIDEND", "uid-1"), true)
				.suggestedType()).isEqualTo(OperationType.DIVIDEND);
	}

	@Test
	void couponMaps() {
		assertThat(TInvestOperationClassifier.classify(op("OPERATION_TYPE_COUPON", "uid-1"), true)
				.suggestedType()).isEqualTo(OperationType.COUPON);
	}

	@Test
	void taxMaps() {
		assertThat(TInvestOperationClassifier.classify(op("OPERATION_TYPE_TAX", null), true)
				.suggestedType()).isEqualTo(OperationType.TAX);
	}

	@Test
	void feeMaps() {
		assertThat(TInvestOperationClassifier.classify(op("OPERATION_TYPE_BROKER_FEE", null), true)
				.suggestedType()).isEqualTo(OperationType.FEE);
	}

	@Test
	void taxRefundRequiresReview() {
		var result = TInvestOperationClassifier.classify(op("OPERATION_TYPE_TAX_REPO_REFUND", null), true);
		assertThat(result.status()).isEqualTo(MappingStatus.REQUIRES_REVIEW);
		assertThat(result.suggestedType()).isNull();
	}

	@Test
	void securitiesInputRequiresReview() {
		var result = TInvestOperationClassifier.classify(op("OPERATION_TYPE_INPUT_SECURITIES", "uid-1"), true);
		assertThat(result.status()).isEqualTo(MappingStatus.REQUIRES_REVIEW);
	}

	@Test
	void unknownTypeUnsupported() {
		var result = TInvestOperationClassifier.classify(op("OPERATION_TYPE_FUNDING", null), true);
		assertThat(result.status()).isEqualTo(MappingStatus.UNSUPPORTED);
	}

	@Test
	void marginRequiresReview() {
		var result = TInvestOperationClassifier.classify(op("OPERATION_TYPE_BUY_MARGIN", "uid-1"), true);
		assertThat(result.status()).isEqualTo(MappingStatus.REQUIRES_REVIEW);
	}

	@Test
	void partialBondRepaymentRequiresReview() {
		var result = TInvestOperationClassifier.classify(op("OPERATION_TYPE_BOND_REPAYMENT", "uid-1"), true);
		assertThat(result.status()).isEqualTo(MappingStatus.REQUIRES_REVIEW);
		assertThat(result.suggestedType()).isEqualTo(OperationType.REDEMPTION);
	}

	@Test
	void missingInstrumentUnresolved() {
		var result = TInvestOperationClassifier.classify(trade("OPERATION_TYPE_BUY", null), false);
		assertThat(result.status()).isEqualTo(MappingStatus.UNRESOLVED_INSTRUMENT);
	}

	@Test
	void unlinkedInstrumentUnresolved() {
		var result = TInvestOperationClassifier.classify(trade("OPERATION_TYPE_BUY", "uid-1"), false);
		assertThat(result.status()).isEqualTo(MappingStatus.UNRESOLVED_INSTRUMENT);
	}

	@Test
	void buyWithoutQuantityInvalid() {
		var result = TInvestOperationClassifier.classify(op("OPERATION_TYPE_BUY", "uid-1"), true);
		assertThat(result.status()).isEqualTo(MappingStatus.INVALID_DATA);
	}

	@Test
	void multipleTradesMapAsCandidateUsingParentAggregates() {
		var operation = new TInvestOperationData(
				null, "1", null, "OPERATION_TYPE_BUY", null, "OPERATION_STATE_EXECUTED", null,
				Instant.parse("2025-01-01T10:00:00Z"), "uid-1", null, null, null, null,
				new TInvestMoneyAmount(new BigDecimal("-100"), "rub"),
				new TInvestMoneyAmount(new BigDecimal("10"), "rub"),
				new TInvestMoneyAmount(new BigDecimal("-1"), "rub"),
				null,
				new BigDecimal("10"), new BigDecimal("10"),
				List.of(
						new TInvestTradeData("t1", Instant.parse("2025-01-01T10:00:00Z"), BigDecimal.ONE, null),
						new TInvestTradeData("t2", Instant.parse("2025-01-01T10:00:01Z"), BigDecimal.ONE, null)
				),
				0,
				"{}",
				false
		);
		var result = TInvestOperationClassifier.classify(operation, true);
		assertThat(result.status()).isEqualTo(MappingStatus.MAPPED_CANDIDATE);
		assertThat(result.suggestedType()).isEqualTo(OperationType.BUY);
	}

	@Test
	void operationWithChildrenMapsAsCandidate() {
		var operation = new TInvestOperationData(
				null, "1", null, "OPERATION_TYPE_BUY", null, "OPERATION_STATE_EXECUTED", null,
				Instant.parse("2025-01-01T10:00:00Z"), "uid-1", null, null, null, null,
				new TInvestMoneyAmount(new BigDecimal("-100"), "rub"),
				new TInvestMoneyAmount(new BigDecimal("10"), "rub"),
				null, null,
				new BigDecimal("10"), new BigDecimal("10"),
				List.of(new TInvestTradeData("t1", Instant.parse("2025-01-01T10:00:00Z"), BigDecimal.ONE, null)),
				2,
				"{}",
				false
		);
		assertThat(TInvestOperationClassifier.classify(operation, true).status())
				.isEqualTo(MappingStatus.MAPPED_CANDIDATE);
	}

	@Test
	void buyCardMapsLikeBuy() {
		var result = TInvestOperationClassifier.classify(trade("OPERATION_TYPE_BUY_CARD", "uid-1"), true);
		assertThat(result.status()).isEqualTo(MappingStatus.MAPPED_CANDIDATE);
		assertThat(result.suggestedType()).isEqualTo(OperationType.BUY);
	}

	@Test
	void sellCardMapsLikeSell() {
		var result = TInvestOperationClassifier.classify(trade("OPERATION_TYPE_SELL_CARD", "uid-1"), true);
		assertThat(result.status()).isEqualTo(MappingStatus.MAPPED_CANDIDATE);
		assertThat(result.suggestedType()).isEqualTo(OperationType.SELL);
	}

	@Test
	void outputPenaltyRequiresReview() {
		var result = TInvestOperationClassifier.classify(op("OPERATION_TYPE_OUTPUT_PENALTY", null), true);
		assertThat(result.status()).isEqualTo(MappingStatus.REQUIRES_REVIEW);
		assertThat(result.suggestedType()).isEqualTo(OperationType.WITHDRAWAL);
		assertThat(result.message()).containsIgnoringCase("penalty");
	}

	@Test
	void ordinaryBuyRemainsMappedCandidate() {
		var result = TInvestOperationClassifier.classify(trade("OPERATION_TYPE_BUY", "uid-1"), true);
		assertThat(result.status()).isEqualTo(MappingStatus.MAPPED_CANDIDATE);
	}

	@Test
	void unrecognizedTypeRequiresReview() {
		var result = TInvestOperationClassifier.classify(op("UNRECOGNIZED", null), true);
		assertThat(result.status()).isEqualTo(MappingStatus.REQUIRES_REVIEW);
	}

	@Test
	void currencyMismatchRequiresReview() {
		var operation = new TInvestOperationData(
				null, "1", null, "OPERATION_TYPE_BUY", null, "OPERATION_STATE_EXECUTED", null,
				Instant.parse("2025-01-01T10:00:00Z"), "uid-1", null, null, null, null,
				new TInvestMoneyAmount(new BigDecimal("-100"), "rub"),
				new TInvestMoneyAmount(new BigDecimal("10"), "usd"),
				null, null,
				BigDecimal.TEN, BigDecimal.TEN,
				List.of(new TInvestTradeData("t1", Instant.parse("2025-01-01T10:00:00Z"), BigDecimal.TEN, null)),
				0, "{}", false
		);
		assertThat(TInvestOperationClassifier.classify(operation, true).status())
				.isEqualTo(MappingStatus.REQUIRES_REVIEW);
	}

	private static TInvestOperationData op(String type, String instrumentUid) {
		return new TInvestOperationData(
				null, "1", null, type, null, "OPERATION_STATE_EXECUTED", null,
				Instant.parse("2025-01-01T10:00:00Z"), instrumentUid, null, null, null, null,
				new TInvestMoneyAmount(BigDecimal.TEN, "rub"), null, null, null,
				null, null, List.of(), 0, "{}", false
		);
	}

	private static TInvestOperationData trade(String type, String instrumentUid) {
		return new TInvestOperationData(
				null, "1", null, type, null, "OPERATION_STATE_EXECUTED", null,
				Instant.parse("2025-01-01T10:00:00Z"), instrumentUid, null, null, null, null,
				new TInvestMoneyAmount(new BigDecimal("-100"), "rub"),
				new TInvestMoneyAmount(new BigDecimal("10"), "rub"),
				null, null,
				BigDecimal.TEN, BigDecimal.TEN,
				List.of(new TInvestTradeData("t1", Instant.parse("2025-01-01T10:00:00Z"), BigDecimal.TEN,
						new TInvestMoneyAmount(new BigDecimal("10"), "rub"))),
				0, "{}", false
		);
	}
}
