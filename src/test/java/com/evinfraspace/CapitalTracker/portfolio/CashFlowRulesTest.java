package com.evinfraspace.CapitalTracker.portfolio;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.evinfraspace.CapitalTracker.common.CurrencyCode;
import com.evinfraspace.CapitalTracker.operation.OperationSource;
import com.evinfraspace.CapitalTracker.operation.OperationType;
import com.evinfraspace.CapitalTracker.operation.PortfolioOperation;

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
	void buyWithAccruedInterestUsesSettlementViaPortfolioOperation() {
		PortfolioOperation buy = trade(
				OperationType.BUY,
				"44",
				"970.99",
				"42723.56",
				"1247.84",
				"43971.40",
				"10"
		);
		// −(settlement + fee) = −(43971.40 + 10)
		assertMoney("-43981.40", CashFlowRules.cashDelta(buy));
	}

	@Test
	void sellWithAccruedInterestUsesSettlementViaPortfolioOperation() {
		PortfolioOperation sell = trade(
				OperationType.SELL,
				"44",
				"970.99",
				"42723.56",
				"1247.84",
				"43971.40",
				"25"
		);
		// +(settlement − fee) = +(43971.40 − 25)
		assertMoney("43946.40", CashFlowRules.cashDelta(sell));
	}

	@Test
	void buyCashEqualsNegatedSettlementPlusFee() {
		BigDecimal settlement = bd("43971.40");
		BigDecimal fee = bd("10");
		assertMoney(
				"-43981.40",
				CashFlowRules.cashDelta(OperationType.BUY, settlement, fee)
		);
	}

	@Test
	void sellCashEqualsSettlementMinusFee() {
		BigDecimal settlement = bd("43971.40");
		BigDecimal fee = bd("25");
		assertMoney(
				"43946.40",
				CashFlowRules.cashDelta(OperationType.SELL, settlement, fee)
		);
	}

	@Test
	void positionQuantityChangesOnlyForBuySellRedemption() {
		assertMoney("10", CashFlowRules.positionQuantityDelta(OperationType.BUY, bd("10")));
		assertMoney("-4", CashFlowRules.positionQuantityDelta(OperationType.SELL, bd("4")));
		assertMoney("-2", CashFlowRules.positionQuantityDelta(OperationType.REDEMPTION, bd("2")));
		assertEquals(0, CashFlowRules.positionQuantityDelta(OperationType.DIVIDEND, null).signum());
		assertEquals(0, CashFlowRules.positionQuantityDelta(OperationType.DEPOSIT, null).signum());
	}

	private static PortfolioOperation trade(
			OperationType type,
			String quantity,
			String unitPrice,
			String amount,
			String accrued,
			String settlement,
			String fee
	) {
		return new PortfolioOperation(
				UUID.randomUUID(),
				UUID.randomUUID(),
				UUID.randomUUID(),
				Instant.parse("2024-01-02T10:00:00Z"),
				type,
				bd(quantity),
				bd(unitPrice),
				bd(amount),
				bd(accrued),
				bd(settlement),
				bd(fee),
				CurrencyCode.RUB,
				null,
				null,
				OperationSource.MANUAL,
				Instant.parse("2024-01-02T10:00:00Z"),
				null,
				null
		);
	}

	private static void assertMoney(String expected, BigDecimal actual) {
		assertEquals(0, bd(expected).compareTo(actual), () -> expected + " vs " + actual);
	}

	private static BigDecimal bd(String value) {
		return new BigDecimal(value);
	}
}
