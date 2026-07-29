package com.evinfraspace.CapitalTracker.operationimport.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.evinfraspace.CapitalTracker.common.CurrencyCode;
import com.evinfraspace.CapitalTracker.operation.OperationType;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * REST/JSON entry for GENERIC_JSON import. Maps to {@code NormalizedImportBatch}.
 *
 * <p>Source is not accepted from the client: the Generic JSON adapter always sets
 * {@code OperationSource.GENERIC_JSON}. Legacy {@code source} fields in JSON are ignored.
 * Broker adapters call the application service directly.
 *
 * <p>{@code sourceOrder} is required ({@code @NotNull}, {@code @Min(0)}); {@code 0} is allowed
 * and duplicates are allowed — {@code sourceOperationId} is the final tie-breaker.
 *
 * <p>Optional {@code accruedInterest}, {@code settlementAmount}, {@code parentSourceOperationId}
 * support bond settlement and parent/child fee linkage. Omitted fields keep backward compatibility.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record ImportPreviewRequest(
		@NotNull UUID accountId,
		@NotEmpty @Valid List<ImportOperationRequest> operations
) {

	public record ImportOperationRequest(
			@NotBlank @Size(max = 128) String sourceOperationId,
			/**
			 * Required order hint from the external source ({@code 0} is allowed).
			 * Not required to be unique within a batch; {@code sourceOperationId} is the final
			 * stable tie-breaker when timestamps and sourceOrder coincide.
			 * Omitted or negative values fail Bean Validation with HTTP 400.
			 */
			@NotNull @Min(0) Integer sourceOrder,
			@NotNull Instant occurredAt,
			@NotNull OperationType type,
			UUID instrumentId,
			@DecimalMin(value = "0", inclusive = false) BigDecimal quantity,
			@DecimalMin(value = "0", inclusive = false) BigDecimal unitPrice,
			@DecimalMin(value = "0", inclusive = false) BigDecimal amount,
			@DecimalMin(value = "0", inclusive = true) BigDecimal fee,
			@NotNull CurrencyCode currency,
			@Size(max = 8192) String rawPayload,
			@DecimalMin(value = "0", inclusive = true) BigDecimal accruedInterest,
			@DecimalMin(value = "0", inclusive = true) BigDecimal settlementAmount,
			@Size(max = 128) String parentSourceOperationId
	) {
		/** Compatibility constructor without settlement / parent fields. */
		public ImportOperationRequest(
				String sourceOperationId,
				Integer sourceOrder,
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
}
