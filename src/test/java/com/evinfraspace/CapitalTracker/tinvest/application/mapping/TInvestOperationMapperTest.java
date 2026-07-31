package com.evinfraspace.CapitalTracker.tinvest.application.mapping;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;

import com.evinfraspace.CapitalTracker.common.CurrencyCode;
import com.evinfraspace.CapitalTracker.operation.OperationSource;
import com.evinfraspace.CapitalTracker.operation.OperationType;
import com.evinfraspace.CapitalTracker.operationimport.NormalizedImportOperation;
import com.evinfraspace.CapitalTracker.tinvest.domain.TInvestMoneyAmount;
import com.evinfraspace.CapitalTracker.tinvest.domain.TInvestOperationData;
import com.evinfraspace.CapitalTracker.tinvest.domain.TInvestTradeData;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

class TInvestOperationMapperTest {

	private static final UUID ACCOUNT_ID = UUID.fromString("10000000-0000-0000-0000-000000000001");
	private static final UUID INSTRUMENT_ID = UUID.fromString("20000000-0000-0000-0000-000000000001");

	private final TInvestOperationMapper mapper = new TInvestOperationMapper();

	@Test
	void depositFixtureMapsEveryField() throws Exception {
		TInvestMappingResult.Mapped mapped = mapped(mapper.map(fixture("deposit-rub.json"), context(), 7));
		assertThat(mapped.sourceOperationIdCandidate()).startsWith("ti:v1:");
		assertThat(mapped.operations()).hasSize(1);
		NormalizedImportOperation row = mapped.operations().getFirst();
		assertThat(row.sourceOperationId()).isEqualTo(mapped.sourceOperationIdCandidate());
		assertThat(row.sourceOrder()).isEqualTo(7);
		assertThat(row.occurredAt()).isEqualTo(Instant.parse("2026-01-10T09:00:00Z"));
		assertThat(row.type()).isEqualTo(OperationType.DEPOSIT);
		assertThat(row.instrumentId()).isNull();
		assertThat(row.quantity()).isNull();
		assertThat(row.unitPrice()).isNull();
		assertThat(row.amount()).isEqualByComparingTo("1000.25");
		assertThat(row.fee()).isEqualByComparingTo("0.00");
		assertThat(row.currency()).isEqualTo(CurrencyCode.RUB);
		assertThat(row.rawPayload()).contains("\"type\":\"input\"");
		assertThat(row.accruedInterest()).isNull();
		assertThat(row.settlementAmount()).isNull();
		assertThat(row.parentSourceOperationId()).isNull();
	}

	@Test
	void withdrawalFixturePreservesMagnitudeAndType() throws Exception {
		NormalizedImportOperation row = mapped(mapper.map(fixture("withdrawal-rub.json"), context(), 8))
				.operations().getFirst();
		assertThat(row.type()).isEqualTo(OperationType.WITHDRAWAL);
		assertThat(row.amount()).isEqualByComparingTo("250.00");
		assertThat(row.currency()).isEqualTo(CurrencyCode.RUB);
		assertThat(row.instrumentId()).isNull();
	}

	@Test
	void buyFixtureMapsParentAndVariantBFeeChild() throws Exception {
		TInvestMappingResult.Mapped mapped = mapped(mapper.map(fixture("buy-single-trade-rub.json"), context(), 9));
		assertThat(mapped.operations()).hasSize(2);
		NormalizedImportOperation parent = mapped.operations().get(0);
		NormalizedImportOperation fee = mapped.operations().get(1);

		assertThat(parent.type()).isEqualTo(OperationType.BUY);
		assertThat(parent.instrumentId()).isEqualTo(INSTRUMENT_ID);
		assertThat(parent.quantity()).isEqualByComparingTo("10");
		assertThat(parent.unitPrice()).isEqualByComparingTo("100.50");
		assertThat(parent.amount()).isNull();
		assertThat(parent.accruedInterest()).isEqualByComparingTo("0.00");
		assertThat(parent.settlementAmount()).isNull();
		assertThat(parent.fee()).isEqualByComparingTo("0.00");
		assertThat(parent.currency()).isEqualTo(CurrencyCode.RUB);
		assertThat(parent.parentSourceOperationId()).isNull();

		assertThat(fee.sourceOperationId()).isEqualTo(parent.sourceOperationId() + ":fee");
		assertThat(fee.sourceOrder()).isEqualTo(parent.sourceOrder());
		assertThat(fee.occurredAt()).isEqualTo(parent.occurredAt());
		assertThat(fee.type()).isEqualTo(OperationType.FEE);
		assertThat(fee.instrumentId()).isNull();
		assertThat(fee.quantity()).isNull();
		assertThat(fee.unitPrice()).isNull();
		assertThat(fee.amount()).isEqualByComparingTo("0.50");
		assertThat(fee.fee()).isEqualByComparingTo("0.00");
		assertThat(fee.currency()).isEqualTo(CurrencyCode.RUB);
		assertThat(fee.parentSourceOperationId()).isEqualTo(parent.sourceOperationId());
	}

	@Test
	void buyWithSettlementOnlyPaymentStillMapsVariantBFee() throws Exception {
		TInvestMappingResult.Mapped mapped = mapped(
				mapper.map(fixture("buy-payment-settlement-only-rub.json"), context(), 11)
		);
		assertThat(mapped.operations()).hasSize(2);
		NormalizedImportOperation parent = mapped.operations().get(0);
		NormalizedImportOperation fee = mapped.operations().get(1);
		assertThat(parent.type()).isEqualTo(OperationType.BUY);
		assertThat(parent.quantity()).isEqualByComparingTo("10");
		assertThat(parent.unitPrice()).isEqualByComparingTo("100.50");
		assertThat(parent.fee()).isEqualByComparingTo("0.00");
		assertThat(fee.type()).isEqualTo(OperationType.FEE);
		assertThat(fee.amount()).isEqualByComparingTo("0.50");
		assertThat(fee.parentSourceOperationId()).isEqualTo(parent.sourceOperationId());
	}

	@Test
	void linkedIncomeFixtureMapsInstrument() throws Exception {
		NormalizedImportOperation row = mapped(mapper.map(fixture("dividend-rub.json"), context(), 10))
				.operations().getFirst();
		assertThat(row.type()).isEqualTo(OperationType.DIVIDEND);
		assertThat(row.instrumentId()).isEqualTo(INSTRUMENT_ID);
		assertThat(row.amount()).isEqualByComparingTo("75.40");
		assertThat(row.currency()).isEqualTo(CurrencyCode.RUB);
	}

	@Test
	void fixturesCoverReviewIgnoredAndErrorOutcomes() throws Exception {
		assertThat(mapper.map(fixture("tax-refund-review.json"), context(), 1))
				.isInstanceOf(TInvestMappingResult.RequiresReview.class);
		TInvestMappingResult.RequiresReview mismatch = (TInvestMappingResult.RequiresReview)
				mapper.map(fixture("buy-payment-mismatch-review.json"), context(), 2);
		assertThat(mismatch.reason()).contains("does not match settlement");
		assertThat(mismatch.reason()).contains("cash-inclusive");
		assertThat(mapper.map(fixture("canceled-ignored.json"), context(), 2))
				.isInstanceOf(TInvestMappingResult.Ignored.class);
		assertThat(mapper.map(fixture("child-broker-fee-ignored.json"), context(), 4))
				.isInstanceOf(TInvestMappingResult.Ignored.class);
		TInvestMappingResult.MappingError error = (TInvestMappingResult.MappingError)
				mapper.map(fixture("unsupported-currency-error.json"), context(), 3);
		assertThat(error.code()).isEqualTo("UNSUPPORTED_CURRENCY");
		assertThat(error.message()).contains("chf");
	}

	@Test
	void multiTradeBuyMapsParentAndVariantBFee() throws Exception {
		TInvestMappingResult.Mapped mapped = mapped(mapper.map(fixture("multi-trade-buy-rub.json"), context(), 12));
		assertThat(mapped.operations()).hasSize(2);
		assertThat(mapped.operations().get(0).type()).isEqualTo(OperationType.BUY);
		assertThat(mapped.operations().get(0).quantity()).isEqualByComparingTo("2");
		assertThat(mapped.operations().get(0).unitPrice()).isEqualByComparingTo("100.50");
		assertThat(mapped.operations().get(1).type()).isEqualTo(OperationType.FEE);
		assertThat(mapped.operations().get(1).amount()).isEqualByComparingTo("0.60");
	}

	@Test
	void buyCardMapsLikeOrdinaryBuy() throws Exception {
		TInvestMappingResult.Mapped mapped = mapped(mapper.map(fixture("buy-card-rub.json"), context(), 13));
		assertThat(mapped.operations()).hasSize(2);
		assertThat(mapped.operations().get(0).type()).isEqualTo(OperationType.BUY);
		assertThat(mapped.operations().get(1).type()).isEqualTo(OperationType.FEE);
	}

	@Test
	void unresolvedInstrumentRequiresReview() throws Exception {
		TInvestMappingContext withoutLinks = new TInvestMappingContext(
				"ext-account", ACCOUNT_ID, Map.of(), Map.of(), 0, 8192
		);
		assertThat(mapper.map(fixture("buy-single-trade-rub.json"), withoutLinks, 0))
				.isInstanceOf(TInvestMappingResult.RequiresReview.class);
	}

	@Test
	void sourceIdIsDeterministicAndIgnoresApiOperationId() throws Exception {
		TInvestOperationData first = fixture("buy-single-trade-rub.json");
		TInvestOperationData second = copyWithApiId(first, "different-unstable-id");
		String firstId = mapper.map(first, context(), 0).sourceOperationIdCandidate();
		String secondId = mapper.map(second, context(), 999).sourceOperationIdCandidate();
		assertThat(firstId).isEqualTo(secondId).matches("ti:v1:[0-9a-f]{64}");
	}

	@Test
	void batchBuildsExistingContractAndDetailedStatistics() throws Exception {
		List<TInvestOperationData> fixtures = List.of(
				fixture("deposit-rub.json"),
				fixture("buy-single-trade-rub.json"),
				fixture("multi-trade-buy-rub.json"),
				fixture("child-broker-fee-ignored.json"),
				fixture("canceled-ignored.json"),
				fixture("unsupported-currency-error.json")
		);
		TInvestMappingBatchResult result = mapper.mapBatch(fixtures, context());

		assertThat(result.batch().accountId()).isEqualTo(ACCOUNT_ID);
		assertThat(result.batch().source()).isEqualTo(OperationSource.T_INVESTMENTS);
		assertThat(result.batch().operations()).hasSize(5);
		assertThat(result.statistics().inputOperations()).isEqualTo(6);
		assertThat(result.statistics().outputRows()).isEqualTo(5);
		assertThat(result.statistics().mapped()).isEqualTo(3);
		assertThat(result.statistics().requiresReview()).isZero();
		assertThat(result.statistics().ignored()).isEqualTo(2);
		assertThat(result.statistics().mappingErrors()).isEqualTo(1);
		assertThat(result.statistics().mappedByType())
				.containsEntry(OperationType.DEPOSIT, 1)
				.containsEntry(OperationType.BUY, 2)
				.containsEntry(OperationType.FEE, 2);
		assertThat(result.statistics().errorCodes()).containsEntry("UNSUPPORTED_CURRENCY", 1);
	}

	@Test
	void nullAndInvalidInputReturnMappingErrorInsteadOfThrowing() {
		assertThat(mapper.map(null, context(), 0)).isInstanceOf(TInvestMappingResult.MappingError.class);
		assertThat(mapper.map(operationWithMissingType(), context(), 0))
				.isInstanceOf(TInvestMappingResult.MappingError.class);
		assertThat(mapper.map(operationWithMissingType(), context(), -1))
				.isInstanceOf(TInvestMappingResult.MappingError.class);
	}

	private static TInvestMappingResult.Mapped mapped(TInvestMappingResult result) {
		assertThat(result).isInstanceOf(TInvestMappingResult.Mapped.class);
		return (TInvestMappingResult.Mapped) result;
	}

	private static TInvestMappingContext context() {
		return new TInvestMappingContext(
				"ext-account",
				ACCOUNT_ID,
				Map.of("uid-sber", INSTRUMENT_ID),
				Map.of("uid-sber", CurrencyCode.RUB),
				0,
				8192
		);
	}

	private static TInvestOperationData fixture(String name) throws IOException {
		JsonNode json;
		try (var input = new ClassPathResource("tinvest/mapper/fixtures/" + name).getInputStream()) {
			json = JsonMapper.builder().build().readTree(input);
		}
		List<TInvestTradeData> trades = new ArrayList<>();
		JsonNode tradeNodes = json.get("trades");
		if (tradeNodes != null) {
			for (JsonNode trade : tradeNodes) {
				trades.add(new TInvestTradeData(
						text(trade, "tradeNumber"),
						instant(trade, "occurredAt"),
						decimal(trade, "quantity"),
						money(trade, "priceAmount", "priceCurrency")
				));
			}
		}
		return new TInvestOperationData(
				null,
				text(json, "apiOperationId"),
				text(json, "parentOperationId"),
				text(json, "operationType"),
				null,
				text(json, "state"),
				text(json, "description"),
				instant(json, "occurredAt"),
				text(json, "instrumentUid"),
				text(json, "positionUid"),
				text(json, "figi"),
				text(json, "ticker"),
				text(json, "classCode"),
				money(json, "paymentAmount", "paymentCurrency"),
				money(json, "priceAmount", "priceCurrency"),
				money(json, "commissionAmount", "commissionCurrency"),
				money(json, "accruedInterestAmount", "accruedInterestCurrency"),
				decimal(json, "quantity"),
				decimal(json, "quantityDone"),
				trades,
				intValue(json, "childOperationCount"),
				text(json, "rawPayload"),
				false
		);
	}

	private static TInvestMoneyAmount money(JsonNode node, String amountField, String currencyField) {
		BigDecimal amount = decimal(node, amountField);
		String currency = text(node, currencyField);
		return amount == null && currency == null ? null : new TInvestMoneyAmount(amount, currency);
	}

	private static String text(JsonNode node, String field) {
		JsonNode value = node.get(field);
		return value == null || value.isNull() ? null : value.asText();
	}

	private static BigDecimal decimal(JsonNode node, String field) {
		String value = text(node, field);
		return value == null || value.isBlank() ? null : new BigDecimal(value);
	}

	private static Instant instant(JsonNode node, String field) {
		String value = text(node, field);
		return value == null ? null : Instant.parse(value);
	}

	private static int intValue(JsonNode node, String field) {
		JsonNode value = node.get(field);
		return value == null || value.isNull() ? 0 : value.asInt();
	}

	private static TInvestOperationData copyWithApiId(TInvestOperationData source, String apiOperationId) {
		return new TInvestOperationData(
				source.cursor(), apiOperationId, source.parentOperationId(), source.operationType(),
				source.apiOperationTypeCode(), source.state(), source.description(), source.occurredAt(),
				source.instrumentUid(), source.positionUid(), source.figi(), source.ticker(), source.classCode(),
				source.payment(), source.price(), source.commission(), source.accruedInterest(), source.quantity(),
				source.quantityDone(), source.trades(), source.childOperationsCount(), source.diagnosticPayload(),
				source.diagnosticPayloadTruncated()
		);
	}

	private static TInvestOperationData operationWithMissingType() {
		return new TInvestOperationData(
				null, "x", null, null, null, "OPERATION_STATE_EXECUTED", null, Instant.EPOCH,
				null, null, null, null, null, new TInvestMoneyAmount(BigDecimal.ONE, "rub"),
				null, null, null, null, null, List.of(), 0, "{}", false
		);
	}
}
