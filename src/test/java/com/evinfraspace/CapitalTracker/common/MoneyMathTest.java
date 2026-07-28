package com.evinfraspace.CapitalTracker.common;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.math.BigDecimal;

import org.junit.jupiter.api.Test;

class MoneyMathTest {

	@Test
	void moneyUsesScaleTwoHalfUp() {
		assertEquals(new BigDecimal("10.13"), MoneyMath.money(new BigDecimal("10.125")));
		assertEquals(new BigDecimal("10.12"), MoneyMath.money(new BigDecimal("10.124")));
	}

	@Test
	void multiplyMoneyUsesExplicitRounding() {
		assertEquals(
				new BigDecimal("11000.00"),
				MoneyMath.multiplyMoney(new BigDecimal("10"), new BigDecimal("1100"))
		);
	}
}
