package com.evinfraspace.CapitalTracker.operationimport;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import com.evinfraspace.CapitalTracker.common.CurrencyCode;
import com.evinfraspace.CapitalTracker.operation.OperationType;

/**
 * Broker-agnostic normalized operation ready for universal import.
 * Not a JPA entity — produced by an external adapter (or GENERIC_JSON entrypoint).
 *
 * <p>{@code parentSourceOperationId} links a child row (typically FEE) to a parent within the same
 * account+source namespace. It is not a raw T-Invest {@code parentOperationId}.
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
		String rawPayload,
		BigDecimal accruedInterest,
		BigDecimal settlementAmount,
		String parentSourceOperationId
) {
	/** Compatibility constructor without settlement / parent fields. */
	public NormalizedImportOperation(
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
		this(sourceOperationId, sourceOrder, occurredAt, type, instrumentId, quantity, unitPrice,
				amount, fee, currency, rawPayload, null, null, null);
	}
}
