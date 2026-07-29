package com.evinfraspace.CapitalTracker.operationimport;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import com.evinfraspace.CapitalTracker.common.CurrencyCode;
import com.evinfraspace.CapitalTracker.operation.OperationType;

/**
 * Broker-agnostic normalized operation ready for universal import.
 * Not a JPA entity — produced by an external adapter (or GENERIC_JSON entrypoint).
 */
public record NormalizedImportOperation(
		String sourceOperationId,
		int sourceOrder,
		Instant occurredAt,
		OperationType type,
		UUID instrumentId,
		BigDecimal quantity,
		BigDecimal unitPrice,
		BigDecimal amount,
		BigDecimal fee,
		CurrencyCode currency,
		String rawPayload
) {
}
