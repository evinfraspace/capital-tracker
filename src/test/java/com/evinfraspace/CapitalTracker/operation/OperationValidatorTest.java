package com.evinfraspace.CapitalTracker.operation;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.evinfraspace.CapitalTracker.common.CurrencyCode;
import com.evinfraspace.CapitalTracker.common.error.DomainException;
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
	void depositRequiresAmountAndRejectsInstrument() {
		assertDoesNotThrow(() -> OperationValidator.validate(request(
				OperationType.DEPOSIT, null, null, null, bd("1000"), bd("0")
		)));
		assertThrows(DomainException.class, () -> OperationValidator.validate(request(
				OperationType.DEPOSIT, UUID.randomUUID(), null, null, bd("1000"), bd("0")
		)));
	}

	@Test
	void rejectsNegativeFee() {
		assertThrows(DomainException.class, () -> OperationValidator.validate(request(
				OperationType.FEE, null, null, null, bd("10"), bd("-1")
		)));
	}

	private static CreateOperationRequest request(
			OperationType type,
			UUID instrumentId,
			BigDecimal quantity,
			BigDecimal unitPrice,
			BigDecimal amount,
			BigDecimal fee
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
				OperationSource.MANUAL
		);
	}

	private static BigDecimal bd(String value) {
		return new BigDecimal(value);
	}
}
