package com.evinfraspace.CapitalTracker.tinvest.application;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.evinfraspace.CapitalTracker.tinvest.domain.TInvestMoneyAmount;
import com.evinfraspace.CapitalTracker.tinvest.domain.TInvestOperationData;
import com.evinfraspace.CapitalTracker.tinvest.domain.TInvestTradeData;

class TInvestProvisionalFingerprintTest {

	@Test
	void deterministicForSameData() {
		var op = sample(List.of(
				new TInvestTradeData("b", Instant.parse("2025-01-01T10:00:00Z"), BigDecimal.ONE,
						new TInvestMoneyAmount(new BigDecimal("10.5"), "rub")),
				new TInvestTradeData("a", Instant.parse("2025-01-01T10:00:01Z"), BigDecimal.ONE,
						new TInvestMoneyAmount(new BigDecimal("10.5"), "rub"))
		));
		String first = TInvestProvisionalFingerprint.compute("acc-1", op);
		String second = TInvestProvisionalFingerprint.compute("acc-1", op);
		assertThat(first).isEqualTo(second);
		assertThat(first).hasSize(64);
	}

	@Test
	void tradeOrderDoesNotChangeFingerprint() {
		var first = sample(List.of(
				new TInvestTradeData("b", Instant.parse("2025-01-01T10:00:00Z"), BigDecimal.ONE,
						new TInvestMoneyAmount(new BigDecimal("10"), "rub")),
				new TInvestTradeData("a", Instant.parse("2025-01-01T10:00:01Z"), BigDecimal.ONE,
						new TInvestMoneyAmount(new BigDecimal("11"), "rub"))
		));
		var second = sample(List.of(
				new TInvestTradeData("a", Instant.parse("2025-01-01T10:00:01Z"), BigDecimal.ONE,
						new TInvestMoneyAmount(new BigDecimal("11"), "rub")),
				new TInvestTradeData("b", Instant.parse("2025-01-01T10:00:00Z"), BigDecimal.ONE,
						new TInvestMoneyAmount(new BigDecimal("10"), "rub"))
		));
		assertThat(TInvestProvisionalFingerprint.compute("acc-1", first))
				.isEqualTo(TInvestProvisionalFingerprint.compute("acc-1", second));
	}

	@Test
	void tradeTimeQuantityPriceAffectFingerprint() {
		var base = sample(List.of(
				new TInvestTradeData("a", Instant.parse("2025-01-01T10:00:00Z"), BigDecimal.ONE,
						new TInvestMoneyAmount(new BigDecimal("10"), "rub"))
		));
		var timeChanged = sample(List.of(
				new TInvestTradeData("a", Instant.parse("2025-01-01T10:00:01Z"), BigDecimal.ONE,
						new TInvestMoneyAmount(new BigDecimal("10"), "rub"))
		));
		var qtyChanged = sample(List.of(
				new TInvestTradeData("a", Instant.parse("2025-01-01T10:00:00Z"), new BigDecimal("2"),
						new TInvestMoneyAmount(new BigDecimal("10"), "rub"))
		));
		var priceChanged = sample(List.of(
				new TInvestTradeData("a", Instant.parse("2025-01-01T10:00:00Z"), BigDecimal.ONE,
						new TInvestMoneyAmount(new BigDecimal("11"), "rub"))
		));
		String baseFp = TInvestProvisionalFingerprint.compute("acc-1", base);
		assertThat(baseFp).isNotEqualTo(TInvestProvisionalFingerprint.compute("acc-1", timeChanged));
		assertThat(baseFp).isNotEqualTo(TInvestProvisionalFingerprint.compute("acc-1", qtyChanged));
		assertThat(baseFp).isNotEqualTo(TInvestProvisionalFingerprint.compute("acc-1", priceChanged));
	}

	@Test
	void apiOperationIdDoesNotAffectFingerprint() {
		var first = sample(List.of());
		var second = new TInvestOperationData(
				first.cursor(), "different-api-id", first.parentOperationId(), first.operationType(),
				first.apiOperationTypeCode(), first.state(), first.description(), first.occurredAt(),
				first.instrumentUid(), first.positionUid(), first.figi(), first.ticker(), first.classCode(),
				first.payment(), first.price(), first.commission(), first.accruedInterest(),
				first.quantity(), first.quantityDone(), first.trades(), first.childOperationsCount(),
				first.diagnosticPayload(), first.diagnosticPayloadTruncated()
		);
		assertThat(TInvestProvisionalFingerprint.compute("acc-1", first))
				.isEqualTo(TInvestProvisionalFingerprint.compute("acc-1", second));
	}

	@Test
	void materialFieldChangeChangesFingerprint() {
		var base = sample(List.of());
		var changed = new TInvestOperationData(
				base.cursor(), base.apiOperationId(), base.parentOperationId(), base.operationType(),
				base.apiOperationTypeCode(), base.state(), base.description(),
				Instant.parse("2025-01-02T10:00:00Z"), base.instrumentUid(),
				base.positionUid(), base.figi(), base.ticker(), base.classCode(),
				base.payment(), base.price(), base.commission(), base.accruedInterest(),
				base.quantity(), base.quantityDone(),
				base.trades(), base.childOperationsCount(), base.diagnosticPayload(),
				base.diagnosticPayloadTruncated()
		);
		assertThat(TInvestProvisionalFingerprint.compute("acc-1", base))
				.isNotEqualTo(TInvestProvisionalFingerprint.compute("acc-1", changed));
	}

	@Test
	void priceCommissionAndAccruedInterestAffectFingerprint() {
		var base = sample(List.of());
		var withMoneyDetails = new TInvestOperationData(
				base.cursor(), base.apiOperationId(), base.parentOperationId(), base.operationType(),
				base.apiOperationTypeCode(), base.state(), base.description(), base.occurredAt(),
				base.instrumentUid(), base.positionUid(), base.figi(), base.ticker(), base.classCode(),
				base.payment(),
				new TInvestMoneyAmount(new BigDecimal("50.25"), "rub"),
				new TInvestMoneyAmount(new BigDecimal("-1.25"), "rub"),
				new TInvestMoneyAmount(new BigDecimal("2.50"), "rub"),
				base.quantity(), base.quantityDone(), base.trades(), base.childOperationsCount(),
				base.diagnosticPayload(), base.diagnosticPayloadTruncated()
		);
		String baseFingerprint = TInvestProvisionalFingerprint.compute("acc-1", base);
		assertThat(baseFingerprint)
				.isNotEqualTo(TInvestProvisionalFingerprint.compute("acc-1", withMoneyDetails));
	}

	private static TInvestOperationData sample(List<TInvestTradeData> trades) {
		return new TInvestOperationData(
				null, "api-1", null, "OPERATION_TYPE_BUY", null, "OPERATION_STATE_EXECUTED", null,
				Instant.parse("2025-01-01T10:00:00Z"), "uid-1", null, null, null, null,
				new TInvestMoneyAmount(new BigDecimal("-100.5"), "rub"),
				null, null, null, new BigDecimal("2"), new BigDecimal("2"),
				trades, 0, "{}", false
		);
	}
}
