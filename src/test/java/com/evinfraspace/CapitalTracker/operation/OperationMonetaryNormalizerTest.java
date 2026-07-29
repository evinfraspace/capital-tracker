package com.evinfraspace.CapitalTracker.operation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.evinfraspace.CapitalTracker.common.CurrencyCode;
import com.evinfraspace.CapitalTracker.common.MoneyMath;
import com.evinfraspace.CapitalTracker.common.error.DomainException;
import com.evinfraspace.CapitalTracker.operation.dto.CreateOperationRequest;

class OperationMonetaryNormalizerTest {

	@Test
	void amountIsDerivedFromNormalizedQuantityAndPrice() {
		CreateOperationRequest request = buy(
				new BigDecimal("44.000000004"),
				new BigDecimal("970.990000004"),
				new BigDecimal("1247.84"),
				null
		);
		NormalizedOperationMoney money = OperationMonetaryNormalizer.normalize(request);

		assertEquals(0, MoneyMath.quantity(new BigDecimal("44.00000000")).compareTo(money.quantity()));
		assertEquals(0, MoneyMath.price(new BigDecimal("970.99000000")).compareTo(money.unitPrice()));
		assertEquals(
				0,
				MoneyMath.multiplyMoney(money.quantity(), money.unitPrice()).compareTo(money.amount())
		);
		assertEquals(0, MoneyMath.money(new BigDecimal("42723.56")).compareTo(money.amount()));
		assertEquals(0, MoneyMath.money(new BigDecimal("43971.40")).compareTo(money.settlementAmount()));
	}

	@Test
	void settlementUsesNormalizedAmountPlusAccrued() {
		NormalizedOperationMoney money = OperationMonetaryNormalizer.normalize(buy(
				new BigDecimal("44"),
				new BigDecimal("970.99"),
				new BigDecimal("1247.8400001"),
				null
		));
		assertEquals(0, MoneyMath.money(new BigDecimal("1247.84")).compareTo(money.accruedInterest()));
		assertEquals(
				0,
				MoneyMath.money(money.amount().add(money.accruedInterest())).compareTo(money.settlementAmount())
		);
	}

	@Test
	void clientSettlementComparedAgainstNormalizedExpected() {
		DomainException ex = assertThrows(DomainException.class, () -> OperationValidator.validate(buy(
				new BigDecimal("44.000000004"),
				new BigDecimal("970.990000004"),
				new BigDecimal("1247.84"),
				new BigDecimal("43971.41")
		)));
		assertEquals("OPERATION_SETTLEMENT_AMOUNT_INCONSISTENT", ex.getCode());
		assertTrueMessageContains(ex.getMessage(), "provided", "expected", "quantity", "unitPrice", "accruedInterest");
	}

	@Test
	void feeNormalizationUsesMoneyScale() {
		NormalizedOperationMoney money = OperationMonetaryNormalizer.normalize(buy(
				new BigDecimal("1"),
				new BigDecimal("100"),
				BigDecimal.ZERO,
				null,
				new BigDecimal("128.170000001")
		));
		assertEquals(0, MoneyMath.money(new BigDecimal("128.17")).compareTo(money.fee()));
	}

	@Test
	void differentBigDecimalScalesCompareEqualAfterNormalization() {
		BigDecimal parentFee = MoneyMath.money(new BigDecimal("128.170000001"));
		BigDecimal childAmount = MoneyMath.money(new BigDecimal("128.17"));
		assertEquals(0, parentFee.compareTo(childAmount));
	}

	private static void assertTrueMessageContains(String message, String... parts) {
		String lower = message.toLowerCase();
		for (String part : parts) {
			if (!lower.contains(part.toLowerCase())) {
				throw new AssertionError("Expected message to contain '" + part + "': " + message);
			}
		}
	}

	private static CreateOperationRequest buy(
			BigDecimal quantity,
			BigDecimal unitPrice,
			BigDecimal accrued,
			BigDecimal settlement
	) {
		return buy(quantity, unitPrice, accrued, settlement, BigDecimal.ZERO);
	}

	private static CreateOperationRequest buy(
			BigDecimal quantity,
			BigDecimal unitPrice,
			BigDecimal accrued,
			BigDecimal settlement,
			BigDecimal fee
	) {
		return new CreateOperationRequest(
				UUID.randomUUID(),
				UUID.randomUUID(),
				Instant.parse("2024-01-01T10:00:00Z"),
				OperationType.BUY,
				quantity,
				unitPrice,
				null,
				fee,
				CurrencyCode.RUB,
				null,
				OperationSource.MANUAL,
				accrued,
				settlement
		);
	}
}
