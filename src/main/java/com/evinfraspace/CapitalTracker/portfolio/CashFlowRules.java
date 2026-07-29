package com.evinfraspace.CapitalTracker.portfolio;

import java.math.BigDecimal;

import com.evinfraspace.CapitalTracker.operation.OperationType;
import com.evinfraspace.CapitalTracker.operation.PortfolioOperation;

/**
 * Single source of truth for cash-flow signs of portfolio operations.
 *
 * <p>Monetary magnitudes ({@code amount}, {@code settlementAmount}, {@code fee},
 * {@code accruedInterest}) are always non-negative. Direction is given by {@link OperationType}.
 *
 * <p>For BUY/SELL/REDEMPTION, cash uses {@code settlementAmount} (notional + accrued interest),
 * not {@code amount} alone:
 * <ul>
 *   <li>BUY → {@code −settlementAmount − fee}</li>
 *   <li>SELL / REDEMPTION → {@code +settlementAmount − fee}</li>
 * </ul>
 *
 * <p>Each operation affects cash only in its own {@link com.evinfraspace.CapitalTracker.common.CurrencyCode};
 * currencies are never netted against each other without FX.
 *
 * <p>Only DEPOSIT/WITHDRAWAL are external capital flows. Margin / negative cash is out of MVP scope.
 */
public final class CashFlowRules {

	private CashFlowRules() {
	}

	/**
	 * Cash delta in the operation's currency, using settlement amount for trade types.
	 */
	public static BigDecimal cashDelta(PortfolioOperation operation) {
		return cashDelta(operation.getType(), operation.getSettlementAmount(), operation.getFee());
	}

	/**
	 * Cash delta from settlement (or plain amount for non-trade types) and fee.
	 * The second argument is the settlement amount for BUY/SELL/REDEMPTION and the operation
	 * amount for all other types.
	 */
	public static BigDecimal cashDelta(OperationType type, BigDecimal settlementOrAmount, BigDecimal fee) {
		BigDecimal principal = settlementOrAmount == null ? BigDecimal.ZERO : settlementOrAmount;
		BigDecimal safeFee = fee == null ? BigDecimal.ZERO : fee;
		return switch (type) {
			case DEPOSIT -> principal;
			case WITHDRAWAL, FEE, TAX -> principal.negate();
			case BUY -> principal.add(safeFee).negate();
			case SELL, DIVIDEND, COUPON, REDEMPTION -> principal.subtract(safeFee);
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

	/**
	 * Whether the operation type updates the cash ledger in its own currency.
	 * Kept in sync with {@link #cashDelta(OperationType, BigDecimal, BigDecimal)}.
	 */
	public static boolean affectsCash(OperationType type) {
		return switch (type) {
			case DEPOSIT, WITHDRAWAL, BUY, SELL, DIVIDEND, COUPON, FEE, TAX, REDEMPTION -> true;
		};
	}
}
