package com.evinfraspace.CapitalTracker.operation;

import java.math.BigDecimal;

/**
 * Monetary fields after project rounding policy, ready to persist or compare.
 *
 * <p>For BUY/SELL: {@code amount = money(quantity × unitPrice)} using already-normalized
 * quantity and unitPrice. {@code settlementAmount = amount + accruedInterest} for trade types
 * that allow accrued interest.
 */
public record NormalizedOperationMoney(
		BigDecimal quantity,
		BigDecimal unitPrice,
		BigDecimal amount,
		BigDecimal accruedInterest,
		BigDecimal settlementAmount,
		BigDecimal fee
) {
}
