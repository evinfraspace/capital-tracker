package com.evinfraspace.CapitalTracker.portfolio;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.math.BigDecimal;

import org.junit.jupiter.api.Test;

import com.evinfraspace.CapitalTracker.operation.OperationType;

class CashFlowRulesTest {

	@Test
	void depositIncreasesCash() {
		assertMoney("100000", CashFlowRules.cashDelta(OperationType.DEPOSIT, bd("100000"), bd("0")));
	}

	@Test
	void withdrawalDecreasesCash() {
		assertMoney("-25000", CashFlowRules.cashDelta(OperationType.WITHDRAWAL, bd("25000"), bd("0")));
	}

	@Test
	void buyWithoutFeeConvertsCashToAssetWithoutChangingCapitalFormulaBase() {
		assertMoney("-10000", CashFlowRules.cashDelta(OperationType.BUY, bd("10000"), bd("0")));
	}

	@Test
	void buyFeeFurtherReducesCash() {
		assertMoney("-10010", CashFlowRules.cashDelta(OperationType.BUY, bd("10000"), bd("10")));
	}

	@Test
	void sellIncreasesCashMinusFee() {
		assertMoney("9950", CashFlowRules.cashDelta(OperationType.SELL, bd("10000"), bd("50")));
	}

	@Test
	void dividendAndCouponIncreaseCash() {
		assertMoney("120", CashFlowRules.cashDelta(OperationType.DIVIDEND, bd("120"), bd("0")));
		assertMoney("80", CashFlowRules.cashDelta(OperationType.COUPON, bd("80"), bd("0")));
	}

	@Test
	void feeAndTaxDecreaseCash() {
		assertMoney("-15", CashFlowRules.cashDelta(OperationType.FEE, bd("15"), bd("0")));
		assertMoney("-30", CashFlowRules.cashDelta(OperationType.TAX, bd("30"), bd("0")));
	}

	@Test
	void redemptionIncreasesCashLikeSell() {
		assertMoney("1000", CashFlowRules.cashDelta(OperationType.REDEMPTION, bd("1000"), bd("0")));
	}

	@Test
	void positionQuantityChangesOnlyForBuySellRedemption() {
		assertMoney("10", CashFlowRules.positionQuantityDelta(OperationType.BUY, bd("10")));
		assertMoney("-4", CashFlowRules.positionQuantityDelta(OperationType.SELL, bd("4")));
		assertMoney("-2", CashFlowRules.positionQuantityDelta(OperationType.REDEMPTION, bd("2")));
		assertEquals(0, CashFlowRules.positionQuantityDelta(OperationType.DIVIDEND, null).signum());
		assertEquals(0, CashFlowRules.positionQuantityDelta(OperationType.DEPOSIT, null).signum());
	}

	private static void assertMoney(String expected, BigDecimal actual) {
		assertEquals(0, bd(expected).compareTo(actual), () -> expected + " vs " + actual);
	}

	private static BigDecimal bd(String value) {
		return new BigDecimal(value);
	}
}
