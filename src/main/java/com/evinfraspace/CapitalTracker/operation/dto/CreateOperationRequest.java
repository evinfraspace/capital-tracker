package com.evinfraspace.CapitalTracker.operation.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import com.evinfraspace.CapitalTracker.common.CurrencyCode;
import com.evinfraspace.CapitalTracker.operation.OperationSource;
import com.evinfraspace.CapitalTracker.operation.OperationType;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Create portfolio operation.
 *
 * <p>Public REST always persists {@link OperationSource#MANUAL}. A non-null client
 * {@code source} other than {@code MANUAL} is rejected; omitted/{@code MANUAL} are accepted.
 * Broker sources are set only by internal import adapters.
 *
 * <p>For {@code BUY} and {@code SELL}, {@code amount} is optional: the server always stores
 * {@code amount = quantity × unitPrice}. If the client sends {@code amount}, it must match exactly
 * (after money-scale normalization). Fee is separate and never included in {@code amount}.
 */
public record CreateOperationRequest(
		@NotNull UUID accountId,
		UUID instrumentId,
		@NotNull Instant occurredAt,
		@NotNull OperationType type,
		@DecimalMin(value = "0", inclusive = false) BigDecimal quantity,
		@DecimalMin(value = "0", inclusive = false) BigDecimal unitPrice,
		@DecimalMin(value = "0", inclusive = false) BigDecimal amount,
		@DecimalMin(value = "0", inclusive = true) BigDecimal fee,
		@NotNull CurrencyCode currency,
		@Size(max = 128) String externalId,
		OperationSource source
) {
}
