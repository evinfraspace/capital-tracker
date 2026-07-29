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
 * {@code amount = quantity × unitPrice} (trade notional). Fee is separate and never included
 * in {@code amount}.
 *
 * <p>{@code accruedInterest} (НКД) is optional (default 0) and allowed only for BUY/SELL/REDEMPTION.
 * {@code settlementAmount} is optional on input; the server always computes
 * {@code settlementAmount = amount + accruedInterest} (for other types, equals amount).
 * If the client sends {@code settlementAmount}, it must match exactly after normalization.
 *
 * <p>Operation currency need not equal the account reporting ({@code baseCurrency}) currency.
 * For instrument-linked types (BUY/SELL/DIVIDEND/COUPON/REDEMPTION) it must match the instrument currency.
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
		OperationSource source,
		@DecimalMin(value = "0", inclusive = true) BigDecimal accruedInterest,
		@DecimalMin(value = "0", inclusive = true) BigDecimal settlementAmount
) {
	/** Compatibility constructor without settlement fields. */
	public CreateOperationRequest(
			UUID accountId,
			UUID instrumentId,
			Instant occurredAt,
			OperationType type,
			BigDecimal quantity,
			BigDecimal unitPrice,
			BigDecimal amount,
			BigDecimal fee,
			CurrencyCode currency,
			String externalId,
			OperationSource source
	) {
		this(accountId, instrumentId, occurredAt, type, quantity, unitPrice, amount, fee,
				currency, externalId, source, null, null);
	}
}
