package com.evinfraspace.CapitalTracker.operation;

import java.math.BigDecimal;
import java.util.EnumSet;
import java.util.Set;

import com.evinfraspace.CapitalTracker.common.MoneyMath;
import com.evinfraspace.CapitalTracker.operation.dto.CreateOperationRequest;

/**
 * Single source of truth for normalizing quantity, unitPrice, fee, accruedInterest,
 * and deriving amount / settlementAmount from those normalized values.
 *
 * <p>Used by manual create, import preview, and import confirm so preview and stored
 * values never diverge due to rounding order.
 */
public final class OperationMonetaryNormalizer {

	private static final Set<OperationType> TRADE_AMOUNT_DERIVED = EnumSet.of(
			OperationType.BUY,
			OperationType.SELL
	);

	private OperationMonetaryNormalizer() {
	}

	public static NormalizedOperationMoney normalize(CreateOperationRequest request) {
		OperationType type = request.type();
		BigDecimal fee = request.fee() == null ? MoneyMath.zeroMoney() : MoneyMath.money(request.fee());
		BigDecimal quantity = request.quantity() == null ? null : MoneyMath.quantity(request.quantity());
		BigDecimal unitPrice = request.unitPrice() == null ? null : MoneyMath.price(request.unitPrice());
		BigDecimal accruedInterest = moneyOrZero(request.accruedInterest());

		BigDecimal amount;
		if (TRADE_AMOUNT_DERIVED.contains(type)) {
			amount = MoneyMath.multiplyMoney(quantity, unitPrice);
		}
		else {
			amount = MoneyMath.money(request.amount());
		}

		BigDecimal settlementAmount = OperationValidator.resolveSettlementAmount(type, amount, accruedInterest);
		return new NormalizedOperationMoney(
				quantity,
				unitPrice,
				amount,
				accruedInterest,
				settlementAmount,
				fee
		);
	}

	public static BigDecimal moneyOrZero(BigDecimal value) {
		if (value == null) {
			return MoneyMath.zeroMoney();
		}
		return MoneyMath.money(value);
	}
}
