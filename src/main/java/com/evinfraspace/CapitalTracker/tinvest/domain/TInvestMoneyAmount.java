package com.evinfraspace.CapitalTracker.tinvest.domain;

import java.math.BigDecimal;

/**
 * Monetary amount from T-Invest MoneyValue / Quotation, converted without double.
 */
public record TInvestMoneyAmount(
		BigDecimal value,
		String currency
) {
}
