package com.evinfraspace.CapitalTracker.portfolio;

import java.math.BigDecimal;
import java.util.List;

import org.springframework.stereotype.Component;

import com.evinfraspace.CapitalTracker.common.MoneyMath;
import com.evinfraspace.CapitalTracker.operation.OperationType;
import com.evinfraspace.CapitalTracker.operation.PortfolioOperation;
import com.evinfraspace.CapitalTracker.portfolio.dto.PortfolioChangeResponse;
import com.evinfraspace.CapitalTracker.portfolio.dto.PortfolioValueResponse;

/**
 * Computes portfolio change between two valuation dates.
 *
 * <pre>
 * investmentResult = endValue - startValue - deposits + withdrawals
 * residualMarketAndTradingResult =
 *     investmentResult - dividends - coupons + fees + taxes
 * </pre>
 *
 * Residual isolates market/trading P&amp;L after explicit income and expense operations.
 * It still mixes realized trading P&amp;L and unrealized mark-to-market; TWR/XIRR are out of scope.
 */
@Component
public class PortfolioChangeCalculator {

	public PortfolioChangeResponse calculate(
			PortfolioValueResponse start,
			PortfolioValueResponse end,
			List<PortfolioOperation> periodOperations
	) {
		BigDecimal deposits = MoneyMath.zeroMoney();
		BigDecimal withdrawals = MoneyMath.zeroMoney();
		BigDecimal dividends = MoneyMath.zeroMoney();
		BigDecimal coupons = MoneyMath.zeroMoney();
		BigDecimal fees = MoneyMath.zeroMoney();
		BigDecimal taxes = MoneyMath.zeroMoney();

		for (PortfolioOperation operation : periodOperations) {
			OperationType type = operation.getType();
			BigDecimal amount = MoneyMath.money(operation.getAmount());
			BigDecimal fee = MoneyMath.money(operation.getFee());

			if (CashFlowRules.isExternalDeposit(type)) {
				deposits = deposits.add(amount);
			} else if (CashFlowRules.isExternalWithdrawal(type)) {
				withdrawals = withdrawals.add(amount);
			} else if (type == OperationType.DIVIDEND) {
				dividends = dividends.add(amount);
			} else if (type == OperationType.COUPON) {
				coupons = coupons.add(amount);
			} else if (type == OperationType.FEE) {
				fees = fees.add(amount);
			} else if (type == OperationType.TAX) {
				taxes = taxes.add(amount);
			}

			if (fee.signum() > 0
					&& (type == OperationType.BUY
					|| type == OperationType.SELL
					|| type == OperationType.DIVIDEND
					|| type == OperationType.COUPON
					|| type == OperationType.REDEMPTION)) {
				fees = fees.add(fee);
			}
		}

		BigDecimal startValue = start.totalValue();
		BigDecimal endValue = end.totalValue();
		BigDecimal netExternalCashFlow = MoneyMath.money(deposits.subtract(withdrawals));
		BigDecimal investmentResult = MoneyMath.money(
				endValue.subtract(startValue).subtract(deposits).add(withdrawals)
		);
		BigDecimal residual = MoneyMath.money(
				investmentResult.subtract(dividends).subtract(coupons).add(fees).add(taxes)
		);

		return new PortfolioChangeResponse(
				start.accountId(),
				start.date(),
				end.date(),
				start.currency(),
				startValue,
				endValue,
				MoneyMath.money(deposits),
				MoneyMath.money(withdrawals),
				netExternalCashFlow,
				investmentResult,
				MoneyMath.money(dividends),
				MoneyMath.money(coupons),
				MoneyMath.money(fees),
				MoneyMath.money(taxes),
				residual
		);
	}
}
