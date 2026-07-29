package com.evinfraspace.CapitalTracker.common;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Centralized monetary scale and rounding rules.
 */
public final class MoneyMath {

	public static final int MONEY_SCALE = 2;
	public static final int PRICE_SCALE = 8;
	public static final int QUANTITY_SCALE = 8;
	public static final RoundingMode ROUNDING = RoundingMode.HALF_UP;

	private MoneyMath() {
	}

	public static BigDecimal money(BigDecimal value) {
		return requireNonNull(value).setScale(MONEY_SCALE, ROUNDING);
	}

	public static BigDecimal price(BigDecimal value) {
		return requireNonNull(value).setScale(PRICE_SCALE, ROUNDING);
	}

	public static BigDecimal quantity(BigDecimal value) {
		return requireNonNull(value).setScale(QUANTITY_SCALE, ROUNDING);
	}

	public static BigDecimal zeroMoney() {
		return BigDecimal.ZERO.setScale(MONEY_SCALE, ROUNDING);
	}

	public static BigDecimal multiplyMoney(BigDecimal quantity, BigDecimal unitPrice) {
		return money(requireNonNull(quantity).multiply(requireNonNull(unitPrice)));
	}

	private static BigDecimal requireNonNull(BigDecimal value) {
		if (value == null) {
			throw new IllegalArgumentException("Numeric value is required");
		}
		return value;
	}
}
