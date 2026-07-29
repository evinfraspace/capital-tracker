package com.evinfraspace.CapitalTracker.portfolio;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.evinfraspace.CapitalTracker.common.CurrencyCode;
import com.evinfraspace.CapitalTracker.common.error.FxConversionRequiredException;
import com.evinfraspace.CapitalTracker.operation.OperationSource;
import com.evinfraspace.CapitalTracker.operation.OperationType;
import com.evinfraspace.CapitalTracker.operation.PortfolioOperation;

class PortfolioFxPolicyTest {

	@Test
	void reportingCurrencyOnlyDoesNotThrow() {
		assertDoesNotThrow(() -> PortfolioFxPolicy.requireReportingCurrencyOperations(
				CurrencyCode.RUB,
				List.of(op(OperationType.DEPOSIT, CurrencyCode.RUB, "100"))
		));
	}

	@Test
	void foreignCurrencyOperationsRequireFxEvenWhenNetZero() {
		FxConversionRequiredException ex = assertThrows(
				FxConversionRequiredException.class,
				() -> PortfolioFxPolicy.requireReportingCurrencyOperations(
						CurrencyCode.RUB,
						List.of(
								op(OperationType.DEPOSIT, CurrencyCode.CNY, "100"),
								op(OperationType.WITHDRAWAL, CurrencyCode.CNY, "100")
						)
				)
		);
		assertEquals(List.of(CurrencyCode.CNY), ex.getCurrencies());
	}

	@Test
	void foreignCurrenciesAreDeduplicatedAndSorted() {
		FxConversionRequiredException ex = assertThrows(
				FxConversionRequiredException.class,
				() -> PortfolioFxPolicy.requireReportingCurrencyOperations(
						CurrencyCode.RUB,
						List.of(
								op(OperationType.DEPOSIT, CurrencyCode.USD, "1"),
								op(OperationType.FEE, CurrencyCode.CNY, "1"),
								op(OperationType.COUPON, CurrencyCode.CNY, "1"),
								op(OperationType.DEPOSIT, CurrencyCode.USD, "2")
						)
				)
		);
		assertEquals(List.of(CurrencyCode.CNY, CurrencyCode.USD), ex.getCurrencies());
	}

	@Test
	void emptyOperationsAreAllowed() {
		assertDoesNotThrow(() -> PortfolioFxPolicy.requireReportingCurrencyOperations(
				CurrencyCode.RUB,
				List.of()
		));
	}

	@Test
	void allOperationTypesAffectCash() {
		for (OperationType type : OperationType.values()) {
			assertTrue(CashFlowRules.affectsCash(type), () -> type + " should affect cash");
		}
	}

	private static PortfolioOperation op(OperationType type, CurrencyCode currency, String amount) {
		BigDecimal money = new BigDecimal(amount);
		return new PortfolioOperation(
				UUID.randomUUID(),
				UUID.randomUUID(),
				null,
				Instant.parse("2024-01-01T10:00:00Z"),
				type,
				null,
				null,
				money,
				BigDecimal.ZERO,
				money,
				BigDecimal.ZERO,
				currency,
				null,
				null,
				OperationSource.MANUAL,
				Instant.parse("2024-01-01T10:00:00Z"),
				null,
				null
		);
	}
}
