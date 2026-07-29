package com.evinfraspace.CapitalTracker.operation;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.evinfraspace.CapitalTracker.common.CurrencyCode;
import com.evinfraspace.CapitalTracker.common.MoneyMath;
import com.evinfraspace.CapitalTracker.common.error.DomainException;
import com.evinfraspace.CapitalTracker.common.error.InconsistentOperationAmountException;
import com.evinfraspace.CapitalTracker.common.error.InvalidOperationFeeException;
import com.evinfraspace.CapitalTracker.operation.dto.CreateOperationRequest;

class OperationValidatorTest {

	@Test
	void buyRequiresInstrumentQuantityAndPrice() {
		assertThrows(DomainException.class, () -> OperationValidator.validate(request(
				OperationType.BUY, null, bd("10"), bd("100"), bd("1000"), bd("0")
		)));
		assertThrows(DomainException.class, () -> OperationValidator.validate(request(
				OperationType.BUY, UUID.randomUUID(), null, bd("100"), bd("1000"), bd("0")
		)));
		assertDoesNotThrow(() -> OperationValidator.validate(request(
				OperationType.BUY, UUID.randomUUID(), bd("10"), bd("100"), bd("1000"), bd("0")
		)));
	}

	@Test
	void buyTenTimesThousandResolvesToTenThousand() {
		CreateOperationRequest buy = request(
				OperationType.BUY, UUID.randomUUID(), bd("10"), bd("1000"), null, bd("0")
		);
		assertDoesNotThrow(() -> OperationValidator.validate(buy));
		assertEquals(0, MoneyMath.money(bd("10000")).compareTo(OperationValidator.resolveAmount(buy)));
	}

	@Test
	void buyRejectsInconsistentClientAmount() {
		assertThrows(InconsistentOperationAmountException.class, () -> OperationValidator.validate(request(
				OperationType.BUY, UUID.randomUUID(), bd("10"), bd("1000"), bd("1"), bd("0")
		)));
	}

	@Test
	void buyAllowsMatchingClientAmount() {
		assertDoesNotThrow(() -> OperationValidator.validate(request(
				OperationType.BUY, UUID.randomUUID(), bd("10"), bd("1000"), bd("10000"), bd("25")
		)));
		assertEquals(
				0,
				MoneyMath.money(bd("10000")).compareTo(OperationValidator.resolveAmount(request(
						OperationType.BUY, UUID.randomUUID(), bd("10"), bd("1000"), bd("10000"), bd("25")
				)))
		);
	}

	@Test
	void depositRequiresAmountAndRejectsInstrument() {
		assertDoesNotThrow(() -> OperationValidator.validate(request(
				OperationType.DEPOSIT, null, null, null, bd("1000"), bd("0")
		)));
		assertThrows(DomainException.class, () -> OperationValidator.validate(request(
				OperationType.DEPOSIT, UUID.randomUUID(), null, null, bd("1000"), bd("0")
		)));
	}

	@Test
	void depositWithNonZeroFeeIsRejected() {
		assertThrows(InvalidOperationFeeException.class, () -> OperationValidator.validate(request(
				OperationType.DEPOSIT, null, null, null, bd("1000"), bd("10")
		)));
	}

	@Test
	void feeOperationWithExtraFeeIsRejected() {
		assertThrows(InvalidOperationFeeException.class, () -> OperationValidator.validate(request(
				OperationType.FEE, null, null, null, bd("15"), bd("1")
		)));
	}

	@Test
	void rejectsNegativeFee() {
		assertThrows(DomainException.class, () -> OperationValidator.validate(request(
				OperationType.BUY, UUID.randomUUID(), bd("1"), bd("10"), bd("10"), bd("-1")
		)));
	}

	@Test
	void buyWithFeeIsAllowed() {
		assertDoesNotThrow(() -> OperationValidator.validate(request(
				OperationType.BUY, UUID.randomUUID(), bd("10"), bd("100"), bd("1000"), bd("5")
		)));
	}

	@Test
	void accruedInterestForbiddenOnDeposit() {
		DomainException ex = assertThrows(DomainException.class, () -> OperationValidator.validate(request(
				OperationType.DEPOSIT, null, null, null, bd("1000"), bd("0"), bd("10"), null
		)));
		assertEquals("OPERATION_ACCRUED_INTEREST_NOT_ALLOWED", ex.getCode());
	}

	@Test
	void negativeAccruedInterestRejected() {
		DomainException ex = assertThrows(DomainException.class, () -> OperationValidator.validate(request(
				OperationType.BUY, UUID.randomUUID(), bd("1"), bd("100"), null, bd("0"), bd("-1"), null
		)));
		assertEquals("OPERATION_ACCRUED_INTEREST_INVALID", ex.getCode());
	}

	@Test
	void inconsistentSettlementAmountRejected() {
		DomainException ex = assertThrows(DomainException.class, () -> OperationValidator.validate(request(
				OperationType.SELL,
				UUID.randomUUID(),
				bd("44"),
				bd("970.99"),
				bd("42723.56"),
				bd("0"),
				bd("1247.84"),
				bd("43971.41")
		)));
		assertEquals("OPERATION_SETTLEMENT_AMOUNT_INCONSISTENT", ex.getCode());
	}

	@Test
	void ofzExampleSettlementIsFortyFourTimesPricePlusAccrued() {
		CreateOperationRequest sell = request(
				OperationType.SELL,
				UUID.randomUUID(),
				bd("44"),
				bd("970.99"),
				null,
				bd("0"),
				bd("1247.84"),
				bd("43971.40")
		);
		assertDoesNotThrow(() -> OperationValidator.validate(sell));
		assertEquals(0, MoneyMath.money(bd("42723.56")).compareTo(OperationValidator.resolveAmount(sell)));
		assertEquals(0, MoneyMath.money(bd("1247.84")).compareTo(OperationValidator.resolveAccruedInterest(sell)));
		assertEquals(0, MoneyMath.money(bd("43971.40")).compareTo(OperationValidator.resolveSettlementAmount(sell)));
	}

	private static CreateOperationRequest request(
			OperationType type,
			UUID instrumentId,
			BigDecimal quantity,
			BigDecimal unitPrice,
			BigDecimal amount,
			BigDecimal fee
	) {
		return request(type, instrumentId, quantity, unitPrice, amount, fee, null, null);
	}

	private static CreateOperationRequest request(
			OperationType type,
			UUID instrumentId,
			BigDecimal quantity,
			BigDecimal unitPrice,
			BigDecimal amount,
			BigDecimal fee,
			BigDecimal accruedInterest,
			BigDecimal settlementAmount
	) {
		return new CreateOperationRequest(
				UUID.randomUUID(),
				instrumentId,
				Instant.parse("2024-01-01T10:00:00Z"),
				type,
				quantity,
				unitPrice,
				amount,
				fee,
				CurrencyCode.RUB,
				null,
				OperationSource.MANUAL,
				accruedInterest,
				settlementAmount
		);
	}

	private static BigDecimal bd(String value) {
		return new BigDecimal(value);
	}
}
