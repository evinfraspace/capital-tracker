package com.evinfraspace.CapitalTracker.portfolio;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.evinfraspace.CapitalTracker.common.CurrencyCode;
import com.evinfraspace.CapitalTracker.common.error.InsufficientCashException;
import com.evinfraspace.CapitalTracker.common.error.InsufficientPositionException;
import com.evinfraspace.CapitalTracker.common.error.PortfolioTimelineViolationException;
import com.evinfraspace.CapitalTracker.operation.OperationSource;
import com.evinfraspace.CapitalTracker.operation.OperationType;
import com.evinfraspace.CapitalTracker.operation.PortfolioOperation;

class PortfolioTimelineValidatorTest {

	private final PortfolioTimelineValidator validator = new PortfolioTimelineValidator();
	private final UUID accountId = UUID.randomUUID();
	private final UUID instrumentId = UUID.randomUUID();

	@Test
	void rejectsBuyExceedingCash() {
		List<PortfolioOperation> existing = List.of(
				op(UUID.randomUUID(), OperationType.DEPOSIT, null, null, null, "1000", "0", "2024-01-01T10:00:00Z")
		);
		PortfolioOperation buy = op(
				UUID.randomUUID(),
				OperationType.BUY,
				instrumentId,
				"2",
				"1000",
				"2000",
				"0",
				"2024-01-02T10:00:00Z"
		);

		InsufficientCashException ex = assertThrows(
				InsufficientCashException.class,
				() -> validator.validateAfterInsert(accountId, OpeningPortfolioState.empty(), existing, buy)
		);
		assertEquals("INSUFFICIENT_CASH", ex.getCode());
		assertEquals(409, ex.getHttpStatus());
	}

	@Test
	void rejectsWithdrawalExceedingCash() {
		List<PortfolioOperation> existing = List.of(
				op(UUID.randomUUID(), OperationType.DEPOSIT, null, null, null, "500", "0", "2024-01-01T10:00:00Z")
		);
		PortfolioOperation withdrawal = op(
				UUID.randomUUID(),
				OperationType.WITHDRAWAL,
				null,
				null,
				null,
				"600",
				"0",
				"2024-01-02T10:00:00Z"
		);

		assertThrows(
				InsufficientCashException.class,
				() -> validator.validateAfterInsert(accountId, OpeningPortfolioState.empty(), existing, withdrawal)
		);
	}

	@Test
	void rejectsFeeOrTaxThatMakesCashNegative() {
		List<PortfolioOperation> existing = List.of(
				op(UUID.randomUUID(), OperationType.DEPOSIT, null, null, null, "20", "0", "2024-01-01T10:00:00Z")
		);
		PortfolioOperation fee = op(
				UUID.randomUUID(), OperationType.FEE, null, null, null, "25", "0", "2024-01-02T10:00:00Z"
		);
		assertThrows(
				InsufficientCashException.class,
				() -> validator.validateAfterInsert(accountId, OpeningPortfolioState.empty(), existing, fee)
		);

		PortfolioOperation tax = op(
				UUID.randomUUID(), OperationType.TAX, null, null, null, "30", "0", "2024-01-02T10:00:00Z"
		);
		assertThrows(
				InsufficientCashException.class,
				() -> validator.validateAfterInsert(accountId, OpeningPortfolioState.empty(), existing, tax)
		);
	}

	@Test
	void acceptsAffordableBuy() {
		List<PortfolioOperation> existing = List.of(
				op(UUID.randomUUID(), OperationType.DEPOSIT, null, null, null, "10000", "0", "2024-01-01T10:00:00Z")
		);
		PortfolioOperation buy = op(
				UUID.randomUUID(),
				OperationType.BUY,
				instrumentId,
				"10",
				"1000",
				"10000",
				"0",
				"2024-01-02T10:00:00Z"
		);
		assertDoesNotThrow(() -> validator.validateAfterInsert(accountId, OpeningPortfolioState.empty(), existing, buy));
	}

	@Test
	void buyFeeReducesCashSeparatelyFromTradeAmount() {
		List<PortfolioOperation> existing = List.of(
				op(UUID.randomUUID(), OperationType.DEPOSIT, null, null, null, "10025", "0", "2024-01-01T10:00:00Z")
		);
		PortfolioOperation buy = op(
				UUID.randomUUID(),
				OperationType.BUY,
				instrumentId,
				"10",
				"1000",
				"10000",
				"25",
				"2024-01-02T10:00:00Z"
		);
		assertDoesNotThrow(() -> validator.validateAfterInsert(accountId, OpeningPortfolioState.empty(), existing, buy));

		PortfolioOperation tooExpensive = op(
				UUID.randomUUID(),
				OperationType.BUY,
				instrumentId,
				"10",
				"1000",
				"10000",
				"26",
				"2024-01-02T10:00:00Z"
		);
		assertThrows(
				InsufficientCashException.class,
				() -> validator.validateAfterInsert(accountId, OpeningPortfolioState.empty(), existing, tooExpensive)
		);
	}

	@Test
	void backdatedSellThatBreaksFuturePositionIsRejected() {
		UUID buyId = UUID.randomUUID();
		UUID sellLaterId = UUID.randomUUID();
		List<PortfolioOperation> existing = List.of(
				op(UUID.randomUUID(), OperationType.DEPOSIT, null, null, null, "10000", "0", "2024-01-01T10:00:00Z"),
				op(buyId, OperationType.BUY, instrumentId, "10", "100", "1000", "0", "2024-01-10T10:00:00Z"),
				op(sellLaterId, OperationType.SELL, instrumentId, "10", "100", "1000", "0", "2024-01-20T10:00:00Z")
		);
		PortfolioOperation midSell = op(
				UUID.randomUUID(),
				OperationType.SELL,
				instrumentId,
				"5",
				"100",
				"500",
				"0",
				"2024-01-15T10:00:00Z"
		);

		PortfolioTimelineViolationException ex = assertThrows(
				PortfolioTimelineViolationException.class,
				() -> validator.validateAfterInsert(accountId, OpeningPortfolioState.empty(), existing, midSell)
		);
		assertEquals("PORTFOLIO_TIMELINE_VIOLATION", ex.getCode());
		assertEquals(409, ex.getHttpStatus());
	}

	@Test
	void backdatedWithdrawalThatBreaksFutureCashIsRejected() {
		List<PortfolioOperation> existing = List.of(
				op(UUID.randomUUID(), OperationType.DEPOSIT, null, null, null, "1000", "0", "2024-01-01T10:00:00Z"),
				op(UUID.randomUUID(), OperationType.WITHDRAWAL, null, null, null, "800", "0", "2024-01-20T10:00:00Z")
		);
		PortfolioOperation midWithdrawal = op(
				UUID.randomUUID(),
				OperationType.WITHDRAWAL,
				null,
				null,
				null,
				"300",
				"0",
				"2024-01-10T10:00:00Z"
		);

		assertThrows(
				PortfolioTimelineViolationException.class,
				() -> validator.validateAfterInsert(accountId, OpeningPortfolioState.empty(), existing, midWithdrawal)
		);
	}

	@Test
	void validBackdatedOperationIsAccepted() {
		List<PortfolioOperation> existing = List.of(
				op(UUID.randomUUID(), OperationType.DEPOSIT, null, null, null, "10000", "0", "2024-01-01T10:00:00Z"),
				op(UUID.randomUUID(), OperationType.BUY, instrumentId, "10", "100", "1000", "0", "2024-01-10T10:00:00Z"),
				op(UUID.randomUUID(), OperationType.SELL, instrumentId, "4", "100", "400", "0", "2024-01-20T10:00:00Z")
		);
		PortfolioOperation midSell = op(
				UUID.randomUUID(),
				OperationType.SELL,
				instrumentId,
				"3",
				"100",
				"300",
				"0",
				"2024-01-15T10:00:00Z"
		);
		assertDoesNotThrow(() -> validator.validateAfterInsert(accountId, OpeningPortfolioState.empty(), existing, midSell));
	}

	@Test
	void immediateOversellUsesInsufficientPosition() {
		List<PortfolioOperation> existing = List.of(
				op(UUID.randomUUID(), OperationType.DEPOSIT, null, null, null, "1000", "0", "2024-01-01T10:00:00Z"),
				op(UUID.randomUUID(), OperationType.BUY, instrumentId, "2", "100", "200", "0", "2024-01-02T10:00:00Z")
		);
		PortfolioOperation sell = op(
				UUID.randomUUID(),
				OperationType.SELL,
				instrumentId,
				"5",
				"100",
				"500",
				"0",
				"2024-01-03T10:00:00Z"
		);

		assertThrows(
				InsufficientPositionException.class,
				() -> validator.validateAfterInsert(accountId, OpeningPortfolioState.empty(), existing, sell)
		);
	}

	@Test
	void rubSurplusDoesNotCoverCnyShortfall_andFailureIncludesCurrency() {
		List<PortfolioOperation> existing = List.of(
				opCurrency(
						UUID.randomUUID(),
						OperationType.DEPOSIT,
						null,
						null,
						null,
						"100000",
						"0",
						"0",
						"100000",
						CurrencyCode.RUB,
						"2024-01-01T10:00:00Z"
				)
		);
		PortfolioOperation cnyWithdrawal = opCurrency(
				UUID.randomUUID(),
				OperationType.WITHDRAWAL,
				null,
				null,
				null,
				"50",
				"0",
				"0",
				"50",
				CurrencyCode.CNY,
				"2024-01-02T10:00:00Z"
		);

		InsufficientCashException ex = assertThrows(
				InsufficientCashException.class,
				() -> validator.validateAfterInsert(accountId, OpeningPortfolioState.empty(), existing, cnyWithdrawal)
		);
		assertEquals("INSUFFICIENT_CASH", ex.getCode());
		assertEquals(409, ex.getHttpStatus());
		assertTrue(ex.getMessage().contains("CNY"));
	}

	@Test
	void ordersByExternalIdWhenSourceOrderTied() {
		Instant at = Instant.parse("2024-01-01T10:00:00Z");
		Instant created = Instant.parse("2024-01-01T12:00:00Z");
		PortfolioOperation withdrawal = new PortfolioOperation(
				UUID.fromString("00000000-0000-0000-0000-000000000002"),
				accountId,
				null,
				at,
				OperationType.WITHDRAWAL,
				null,
				null,
				new BigDecimal("100"),
				BigDecimal.ZERO,
				CurrencyCode.RUB,
				"z-withdrawal",
				OperationSource.GENERIC_JSON,
				created,
				1,
				null
		);
		PortfolioOperation deposit = new PortfolioOperation(
				UUID.fromString("00000000-0000-0000-0000-000000000001"),
				accountId,
				null,
				at,
				OperationType.DEPOSIT,
				null,
				null,
				new BigDecimal("100"),
				BigDecimal.ZERO,
				CurrencyCode.RUB,
				"a-deposit",
				OperationSource.GENERIC_JSON,
				created,
				1,
				null
		);

		assertDoesNotThrow(() -> validator.validateMergedTimeline(
				accountId,
				OpeningPortfolioState.empty(),
				List.of(withdrawal, deposit),
				Set.of(withdrawal.getId(), deposit.getId())
		));
	}

	private PortfolioOperation op(
			UUID id,
			OperationType type,
			UUID instrumentId,
			String quantity,
			String unitPrice,
			String amount,
			String fee,
			String occurredAt
	) {
		return opCurrency(
				id,
				type,
				instrumentId,
				quantity,
				unitPrice,
				amount,
				fee,
				"0",
				amount,
				CurrencyCode.RUB,
				occurredAt
		);
	}

	private PortfolioOperation opCurrency(
			UUID id,
			OperationType type,
			UUID instrumentId,
			String quantity,
			String unitPrice,
			String amount,
			String fee,
			String accrued,
			String settlement,
			CurrencyCode currency,
			String occurredAt
	) {
		return new PortfolioOperation(
				id,
				accountId,
				instrumentId,
				Instant.parse(occurredAt),
				type,
				quantity == null ? null : new BigDecimal(quantity),
				unitPrice == null ? null : new BigDecimal(unitPrice),
				new BigDecimal(amount),
				new BigDecimal(accrued),
				new BigDecimal(settlement),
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
