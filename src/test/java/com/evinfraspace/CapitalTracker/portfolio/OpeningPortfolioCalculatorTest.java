package com.evinfraspace.CapitalTracker.portfolio;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.evinfraspace.CapitalTracker.common.CurrencyCode;
import com.evinfraspace.CapitalTracker.common.error.DomainException;
import com.evinfraspace.CapitalTracker.operation.OperationSource;
import com.evinfraspace.CapitalTracker.operation.OperationType;
import com.evinfraspace.CapitalTracker.operation.PortfolioOperation;

class OpeningPortfolioCalculatorTest {

	private final PositionCalculator calculator = new PositionCalculator();
	private final PortfolioTimelineValidator timelineValidator = new PortfolioTimelineValidator();
	private final UUID accountId = UUID.randomUUID();
	private final UUID instrumentId = UUID.randomUUID();
	private final Instant effectiveAt = Instant.parse("2026-01-01T00:00:00Z");

	@Test
	void openingRub_allowsWithdrawal() {
		OpeningPortfolioState opening = opening(
				Map.of(CurrencyCode.RUB, new BigDecimal("80000")),
				Map.of()
		);
		List<PortfolioOperation> ops = List.of(
				op(OperationType.WITHDRAWAL, null, "25000", "0", "2026-01-10T10:00:00Z")
		);

		timelineValidator.validateMergedTimeline(accountId, opening, ops, ops.stream().map(PortfolioOperation::getId).collect(java.util.stream.Collectors.toSet()));
		assertEquals(0, new BigDecimal("55000").compareTo(
				calculator.cashBalance(opening, ops, Instant.parse("2026-01-10T23:59:59Z"), CurrencyCode.RUB)
		));
	}

	@Test
	void openingCny_doesNotCoverRubWithdrawal() {
		OpeningPortfolioState opening = opening(
				Map.of(CurrencyCode.CNY, new BigDecimal("5000")),
				Map.of()
		);
		List<PortfolioOperation> ops = List.of(
				opCurrency(OperationType.WITHDRAWAL, null, "1000", "0", CurrencyCode.RUB, "2026-01-10T10:00:00Z")
		);

		DomainException ex = assertThrows(
				DomainException.class,
				() -> timelineValidator.validateMergedTimeline(
						accountId,
						opening,
						ops,
						ops.stream().map(PortfolioOperation::getId).collect(java.util.stream.Collectors.toSet())
				)
		);
		assertEquals("INSUFFICIENT_CASH", ex.getCode());
	}

	@Test
	void openingPosition_allowsSell() {
		OpeningPortfolioState opening = opening(
				Map.of(CurrencyCode.RUB, new BigDecimal("100")),
				Map.of(instrumentId, position(instrumentId, "44", "965.30", CurrencyCode.RUB))
		);
		List<PortfolioOperation> ops = List.of(
				opQty(OperationType.SELL, instrumentId, "10", "970", "9700", "0", "2026-01-10T10:00:00Z")
		);

		timelineValidator.validateMergedTimeline(
				accountId,
				opening,
				ops,
				ops.stream().map(PortfolioOperation::getId).collect(java.util.stream.Collectors.toSet())
		);
		assertEquals(0, new BigDecimal("34").compareTo(
				calculator.quantityAt(opening, ops, instrumentId, Instant.parse("2026-01-10T23:59:59Z"))
		));
	}

	@Test
	void sellBeyondOpening_rejected() {
		OpeningPortfolioState opening = opening(
				Map.of(),
				Map.of(instrumentId, position(instrumentId, "5", "100", CurrencyCode.RUB))
		);
		List<PortfolioOperation> ops = List.of(
				opQty(OperationType.SELL, instrumentId, "6", "100", "600", "0", "2026-01-10T10:00:00Z")
		);

		DomainException ex = assertThrows(
				DomainException.class,
				() -> timelineValidator.validateMergedTimeline(
						accountId,
						opening,
						ops,
						ops.stream().map(PortfolioOperation::getId).collect(java.util.stream.Collectors.toSet())
				)
		);
		assertEquals("INSUFFICIENT_POSITION", ex.getCode());
	}

	@Test
	void ops_modifyOpeningState() {
		OpeningPortfolioState opening = opening(
				Map.of(CurrencyCode.RUB, new BigDecimal("100000")),
				Map.of(instrumentId, position(instrumentId, "10", "1000", CurrencyCode.RUB))
		);
		List<PortfolioOperation> ops = List.of(
				opQty(OperationType.BUY, instrumentId, "5", "1000", "5000", "0", "2026-01-05T10:00:00Z"),
				op(OperationType.WITHDRAWAL, null, "2000", "0", "2026-01-06T10:00:00Z"),
				opQty(OperationType.SELL, instrumentId, "3", "1100", "3300", "0", "2026-01-07T10:00:00Z")
		);

		Instant asOf = Instant.parse("2026-01-07T23:59:59Z");
		// cash: 100000 - 5000 - 2000 + 3300 = 96300
		assertEquals(0, new BigDecimal("96300").compareTo(
				calculator.cashBalance(opening, ops, asOf, CurrencyCode.RUB)
		));
		// qty: 10 + 5 - 3 = 12
		assertEquals(0, new BigDecimal("12").compareTo(
				calculator.quantityAt(opening, ops, instrumentId, asOf)
		));
	}

	@Test
	void asOfEqualsEffectiveAt_returnsOpening() {
		OpeningPortfolioState opening = opening(
				Map.of(CurrencyCode.RUB, new BigDecimal("80000"), CurrencyCode.CNY, new BigDecimal("500")),
				Map.of(instrumentId, position(instrumentId, "44", "965.30", CurrencyCode.RUB))
		);
		List<PortfolioOperation> laterOps = List.of(
				op(OperationType.WITHDRAWAL, null, "1000", "0", "2026-01-10T10:00:00Z")
		);

		Map<CurrencyCode, BigDecimal> cash = calculator.cashBalances(opening, laterOps, effectiveAt);
		assertEquals(2, cash.size());
		assertEquals(0, new BigDecimal("80000").compareTo(cash.get(CurrencyCode.RUB)));
		assertEquals(0, new BigDecimal("500").compareTo(cash.get(CurrencyCode.CNY)));
		assertEquals(0, new BigDecimal("44").compareTo(
				calculator.quantityAt(opening, laterOps, instrumentId, effectiveAt)
		));
	}

	@Test
	void asOfBeforeEffectiveAt_throwsPortfolioBeforeTrackingStart() {
		OpeningPortfolioState opening = opening(
				Map.of(CurrencyCode.RUB, new BigDecimal("1000")),
				Map.of()
		);

		DomainException ex = assertThrows(
				DomainException.class,
				() -> calculator.cashBalance(
						opening,
						List.of(),
						Instant.parse("2025-12-31T23:59:59Z"),
						CurrencyCode.RUB
				)
		);
		assertEquals("PORTFOLIO_BEFORE_TRACKING_START", ex.getCode());
	}

	@Test
	void emptyOpening_worksAsBefore() {
		List<PortfolioOperation> ops = List.of(
				op(OperationType.DEPOSIT, null, "100000", "0", "2024-01-01T10:00:00Z"),
				opQty(OperationType.BUY, instrumentId, "10", "1000", "10000", "0", "2024-01-02T10:00:00Z")
		);

		OpeningPortfolioState empty = OpeningPortfolioState.empty();
		timelineValidator.validateMergedTimeline(
				accountId,
				empty,
				ops,
				ops.stream().map(PortfolioOperation::getId).collect(java.util.stream.Collectors.toSet())
		);
		assertEquals(0, new BigDecimal("90000").compareTo(
				calculator.cashBalance(empty, ops, Instant.parse("2024-01-02T23:59:59Z"), CurrencyCode.RUB)
		));
		assertEquals(0, new BigDecimal("10").compareTo(
				calculator.quantityAt(empty, ops, instrumentId, Instant.parse("2024-01-02T23:59:59Z"))
		));
	}

	private OpeningPortfolioState opening(
			Map<CurrencyCode, BigDecimal> cash,
			Map<UUID, OpeningPositionState> positions
	) {
		return new OpeningPortfolioState(effectiveAt, cash, positions);
	}

	private static OpeningPositionState position(
			UUID instrumentId,
			String quantity,
			String valuationUnitPrice,
			CurrencyCode currency
	) {
		return new OpeningPositionState(
				instrumentId,
				new BigDecimal(quantity),
				new BigDecimal(valuationUnitPrice),
				currency
		);
	}

	private PortfolioOperation op(
			OperationType type,
			UUID instrumentId,
			String amount,
			String fee,
			String occurredAt
	) {
		return opQty(type, instrumentId, null, null, amount, fee, occurredAt);
	}

	private PortfolioOperation opQty(
			OperationType type,
			UUID instrumentId,
			String quantity,
			String unitPrice,
			String amount,
			String fee,
			String occurredAt
	) {
		return opCurrency(type, instrumentId, quantity, unitPrice, amount, fee, CurrencyCode.RUB, occurredAt);
	}

	private PortfolioOperation opCurrency(
			OperationType type,
			UUID instrumentId,
			String amount,
			String fee,
			CurrencyCode currency,
			String occurredAt
	) {
		return opCurrency(type, instrumentId, null, null, amount, fee, currency, occurredAt);
	}

	private PortfolioOperation opCurrency(
			OperationType type,
			UUID instrumentId,
			String quantity,
			String unitPrice,
			String amount,
			String fee,
			CurrencyCode currency,
			String occurredAt
	) {
		return new PortfolioOperation(
				UUID.randomUUID(),
				accountId,
				instrumentId,
				Instant.parse(occurredAt),
				type,
				quantity == null ? null : new BigDecimal(quantity),
				unitPrice == null ? null : new BigDecimal(unitPrice),
				new BigDecimal(amount),
				BigDecimal.ZERO,
				new BigDecimal(amount),
				new BigDecimal(fee),
				currency,
				null,
				null,
				OperationSource.MANUAL,
				Instant.parse(occurredAt),
				null,
				null
		);
	}
}
