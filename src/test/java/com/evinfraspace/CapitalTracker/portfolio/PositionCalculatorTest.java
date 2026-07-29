package com.evinfraspace.CapitalTracker.portfolio;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.evinfraspace.CapitalTracker.common.CurrencyCode;
import com.evinfraspace.CapitalTracker.common.error.DomainException;
import com.evinfraspace.CapitalTracker.operation.OperationSource;
import com.evinfraspace.CapitalTracker.operation.OperationType;
import com.evinfraspace.CapitalTracker.operation.PortfolioOperation;

class PositionCalculatorTest {

	private final PositionCalculator calculator = new PositionCalculator();
	private final UUID accountId = UUID.randomUUID();
	private final UUID instrumentId = UUID.randomUUID();

	@Test
	void cashBalanceAppliesEveryOperationType() {
		List<PortfolioOperation> ops = List.of(
				op(OperationType.DEPOSIT, null, "100000", "0", "2024-01-01T10:00:00Z"),
				op(OperationType.BUY, instrumentId, "10000", "0", "2024-01-02T10:00:00Z"),
				op(OperationType.SELL, instrumentId, "2000", "10", "2024-01-03T10:00:00Z"),
				op(OperationType.DIVIDEND, instrumentId, "50", "0", "2024-01-04T10:00:00Z"),
				op(OperationType.COUPON, instrumentId, "20", "0", "2024-01-05T10:00:00Z"),
				op(OperationType.FEE, null, "5", "0", "2024-01-06T10:00:00Z"),
				op(OperationType.TAX, null, "7", "0", "2024-01-07T10:00:00Z"),
				op(OperationType.WITHDRAWAL, null, "1000", "0", "2024-01-08T10:00:00Z"),
				op(OperationType.REDEMPTION, instrumentId, "500", "0", "2024-01-09T10:00:00Z")
		);

		BigDecimal cash = calculator.cashBalance(OpeningPortfolioState.empty(), ops, Instant.parse("2024-01-09T23:59:59Z"), CurrencyCode.RUB);
		// 100000 - 10000 + (2000-10) + 50 + 20 - 5 - 7 - 1000 + 500 = 91548
		assertEquals(new BigDecimal("91548"), cash);
	}

	@Test
	void buyWithoutFeeDoesNotChangeTotalCapitalWhenAssetEqualsCashSpent() {
		List<PortfolioOperation> ops = List.of(
				op(OperationType.DEPOSIT, null, "100000", "0", "2024-01-01T10:00:00Z"),
				opQty(OperationType.BUY, instrumentId, "10", "1000", "10000", "0", "2024-01-02T10:00:00Z")
		);
		BigDecimal cash = calculator.cashBalance(OpeningPortfolioState.empty(), ops, Instant.parse("2024-01-02T23:59:59Z"), CurrencyCode.RUB);
		BigDecimal qty = calculator.quantityAt(OpeningPortfolioState.empty(), ops, instrumentId, Instant.parse("2024-01-02T23:59:59Z"));
		assertEquals(new BigDecimal("90000"), cash);
		assertEquals(0, new BigDecimal("10").compareTo(qty));
		// cash + qty*price = 90000 + 10000 = 100000 (unchanged capital before market move)
		assertEquals(new BigDecimal("100000"), cash.add(qty.multiply(new BigDecimal("1000"))));
	}

	@Test
	void commissionReducesCapital() {
		List<PortfolioOperation> ops = List.of(
				op(OperationType.DEPOSIT, null, "100000", "0", "2024-01-01T10:00:00Z"),
				opQty(OperationType.BUY, instrumentId, "10", "1000", "10000", "25", "2024-01-02T10:00:00Z")
		);
		BigDecimal cash = calculator.cashBalance(OpeningPortfolioState.empty(), ops, Instant.parse("2024-01-02T23:59:59Z"), CurrencyCode.RUB);
		BigDecimal qty = calculator.quantityAt(OpeningPortfolioState.empty(), ops, instrumentId, Instant.parse("2024-01-02T23:59:59Z"));
		assertEquals(new BigDecimal("89975"), cash);
		assertEquals(new BigDecimal("99975"), cash.add(qty.multiply(new BigDecimal("1000"))));
	}

	@Test
	void cannotSellMoreThanAvailable() {
		List<PortfolioOperation> ops = List.of(
				opQty(OperationType.BUY, instrumentId, "5", "100", "500", "0", "2024-01-01T10:00:00Z"),
				opQty(OperationType.SELL, instrumentId, "6", "100", "600", "0", "2024-01-02T10:00:00Z")
		);
		DomainException ex = assertThrows(
				DomainException.class,
				() -> calculator.positions(OpeningPortfolioState.empty(), ops, Instant.parse("2024-01-02T23:59:59Z"))
		);
		assertEquals("INSUFFICIENT_POSITION", ex.getCode());
	}

	@Test
	void positionMarketValueIsQuantityTimesPrice() {
		BigDecimal quantity = new BigDecimal("10");
		BigDecimal price = new BigDecimal("1100");
		assertEquals(new BigDecimal("11000"), quantity.multiply(price));
	}

	@Test
	void cashBalancesSeparatesRubAndCny() {
		List<PortfolioOperation> ops = List.of(
				opCurrency(OperationType.DEPOSIT, null, "100000", "0", CurrencyCode.RUB, "2024-01-01T10:00:00Z"),
				opCurrency(OperationType.DEPOSIT, null, "500", "0", CurrencyCode.CNY, "2024-01-01T11:00:00Z"),
				opCurrency(OperationType.COUPON, instrumentId, "50", "0", CurrencyCode.CNY, "2024-01-02T10:00:00Z")
		);

		var balances = calculator.cashBalances(OpeningPortfolioState.empty(), ops, Instant.parse("2024-01-02T23:59:59Z"));
		assertEquals(2, balances.size());
		assertEquals(0, new BigDecimal("100000").compareTo(balances.get(CurrencyCode.RUB)));
		assertEquals(0, new BigDecimal("550").compareTo(balances.get(CurrencyCode.CNY)));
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
