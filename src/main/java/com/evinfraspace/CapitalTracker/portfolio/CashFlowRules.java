package com.evinfraspace.CapitalTracker.portfolio;

import java.math.BigDecimal;

import com.evinfraspace.CapitalTracker.operation.OperationType;
import com.evinfraspace.CapitalTracker.operation.PortfolioOperation;

/**
 * Single source of truth for cash-flow signs of portfolio operations.
 *
 * <p>{@code amount} and {@code fee} are always non-negative. For BUY/SELL, {@code amount} is the
 * trade notional ({@code quantity × unitPrice}); {@code fee} is applied separately.
 * Only DEPOSIT/WITHDRAWAL are external capital flows. Margin / negative cash is out of MVP scope.
 */
public final class CashFlowRules {

	private CashFlowRules() {
	}

	public static BigDecimal cashDelta(PortfolioOperation operation) {
		return cashDelta(operation.getType(), operation.getAmount(), operation.getFee());
	}

	public static BigDecimal cashDelta(OperationType type, BigDecimal amount, BigDecimal fee) {
		BigDecimal safeFee = fee == null ? BigDecimal.ZERO : fee;
		return switch (type) {
			case DEPOSIT -> amount;
			case WITHDRAWAL, FEE, TAX -> amount.negate();
			case BUY -> amount.add(safeFee).negate();
			case SELL, DIVIDEND, COUPON, REDEMPTION -> amount.subtract(safeFee);
		};
	}

	public static BigDecimal positionQuantityDelta(PortfolioOperation operation) {
		return positionQuantityDelta(operation.getType(), operation.getQuantity());
	}

	public static BigDecimal positionQuantityDelta(OperationType type, BigDecimal quantity) {
		if (quantity == null) {
			return BigDecimal.ZERO;
		}
		return switch (type) {
			case BUY -> quantity;
			case SELL, REDEMPTION -> quantity.negate();
			default -> BigDecimal.ZERO;
		};
	}

	public static boolean isExternalDeposit(OperationType type) {
		return type == OperationType.DEPOSIT;
	}

	public static boolean isExternalWithdrawal(OperationType type) {
		return type == OperationType.WITHDRAWAL;
	}
}
