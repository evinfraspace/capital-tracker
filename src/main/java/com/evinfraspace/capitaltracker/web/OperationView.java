package com.evinfraspace.CapitalTracker.web;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;

import com.evinfraspace.CapitalTracker.account.BrokerType;
import com.evinfraspace.CapitalTracker.common.CurrencyCode;
import com.evinfraspace.CapitalTracker.operation.OperationSource;
import com.evinfraspace.CapitalTracker.operation.OperationType;

/**
 * HTML view of a portfolio operation with resolved account/instrument labels.
 */
public record OperationView(
		UUID id,
		LocalDateTime occurredAtLocal,
		OperationType type,
		String accountName,
		BrokerType broker,
		String instrumentTicker,
		String instrumentName,
		BigDecimal quantity,
		BigDecimal unitPrice,
		BigDecimal amount,
		BigDecimal accruedInterest,
		BigDecimal settlementAmount,
		BigDecimal fee,
		BigDecimal cashDelta,
		CurrencyCode currency,
		String externalId,
		OperationSource source
) {
	public boolean showTradeSettlementDetails() {
		return type == OperationType.BUY
				|| type == OperationType.SELL
				|| type == OperationType.REDEMPTION;
	}

	public boolean hasAccruedInterest() {
		return accruedInterest != null && accruedInterest.signum() > 0;
	}
}
