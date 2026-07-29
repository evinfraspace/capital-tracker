package com.evinfraspace.CapitalTracker.tinvest.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/**
 * One OperationItem mapped away from protobuf types.
 * {@code apiOperationId} is diagnostic only — official docs note it may change over time.
 */
public record TInvestOperationData(
		String cursor,
		String apiOperationId,
		String parentOperationId,
		String operationType,
		Integer apiOperationTypeCode,
		String state,
		String description,
		Instant occurredAt,
		String instrumentUid,
		String positionUid,
		String figi,
		String ticker,
		String classCode,
		TInvestMoneyAmount payment,
		TInvestMoneyAmount price,
		TInvestMoneyAmount commission,
		TInvestMoneyAmount accruedInterest,
		BigDecimal quantity,
		BigDecimal quantityDone,
		List<TInvestTradeData> trades,
		int childOperationsCount,
		String diagnosticPayload,
		boolean diagnosticPayloadTruncated
) {
}
