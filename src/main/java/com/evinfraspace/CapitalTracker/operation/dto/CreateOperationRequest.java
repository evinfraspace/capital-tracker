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

public record CreateOperationRequest(
		@NotNull UUID accountId,
		UUID instrumentId,
		@NotNull Instant occurredAt,
		@NotNull OperationType type,
		@DecimalMin(value = "0", inclusive = false) BigDecimal quantity,
		@DecimalMin(value = "0", inclusive = false) BigDecimal unitPrice,
		@NotNull @DecimalMin(value = "0", inclusive = false) BigDecimal amount,
		@DecimalMin(value = "0", inclusive = true) BigDecimal fee,
		@NotNull CurrencyCode currency,
		@Size(max = 128) String externalId,
		OperationSource source
) {
}
