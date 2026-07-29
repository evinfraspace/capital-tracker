package com.evinfraspace.CapitalTracker.operation.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import com.evinfraspace.CapitalTracker.common.CurrencyCode;
import com.evinfraspace.CapitalTracker.operation.OperationSource;
import com.evinfraspace.CapitalTracker.operation.OperationType;
import com.evinfraspace.CapitalTracker.operation.PortfolioOperation;

public record OperationResponse(
		UUID id,
		UUID accountId,
		UUID instrumentId,
		Instant occurredAt,
		OperationType type,
		BigDecimal quantity,
		BigDecimal unitPrice,
		BigDecimal amount,
		BigDecimal accruedInterest,
		BigDecimal settlementAmount,
		BigDecimal fee,
		CurrencyCode currency,
		String externalId,
		String parentExternalId,
		OperationSource source,
		Instant createdAt
) {
	public static OperationResponse from(PortfolioOperation operation) {
		return new OperationResponse(
				operation.getId(),
				operation.getAccountId(),
				operation.getInstrumentId(),
				operation.getOccurredAt(),
				operation.getType(),
				operation.getQuantity(),
				operation.getUnitPrice(),
				operation.getAmount(),
				operation.getAccruedInterest(),
				operation.getSettlementAmount(),
				operation.getFee(),
				operation.getCurrency(),
				operation.getExternalId(),
				operation.getParentExternalId(),
				operation.getSource(),
				operation.getCreatedAt()
		);
	}
}
