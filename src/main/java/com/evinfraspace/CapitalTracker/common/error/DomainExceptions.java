package com.evinfraspace.CapitalTracker.common.error;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Collection;
import java.util.UUID;

import org.springframework.http.HttpStatus;

import com.evinfraspace.CapitalTracker.common.CurrencyCode;
import com.evinfraspace.CapitalTracker.operation.OperationType;

public final class DomainExceptions {

	private DomainExceptions() {
	}

	public static DomainException notFound(String message) {
		return new DomainException("NOT_FOUND", message, HttpStatus.NOT_FOUND.value());
	}

	public static DomainException badRequest(String code, String message) {
		return new DomainException(code, message, HttpStatus.BAD_REQUEST.value());
	}

	public static DomainException conflict(String code, String message) {
		return new DomainException(code, message, HttpStatus.CONFLICT.value());
	}

	public static DomainException currencyMismatch(String message) {
		return badRequest("CURRENCY_MISMATCH", message);
	}

	public static InsufficientPositionException insufficientPosition(
			UUID accountId,
			UUID instrumentId,
			BigDecimal required,
			BigDecimal available,
			Instant occurredAt
	) {
		return new InsufficientPositionException(accountId, instrumentId, required, available, occurredAt);
	}

	public static InsufficientCashException insufficientCash(
			UUID accountId,
			CurrencyCode currency,
			BigDecimal required,
			BigDecimal available,
			Instant occurredAt
	) {
		return new InsufficientCashException(accountId, currency, required, available, occurredAt);
	}

	public static FxConversionRequiredException fxConversionRequired(Collection<CurrencyCode> currencies) {
		return new FxConversionRequiredException(currencies);
	}

	public static DomainException instrumentCurrencyMismatch(String message) {
		return badRequest("OPERATION_INSTRUMENT_CURRENCY_MISMATCH", message);
	}

	public static InconsistentOperationAmountException inconsistentOperationAmount(
			BigDecimal provided,
			BigDecimal expected
	) {
		return new InconsistentOperationAmountException(provided, expected);
	}

	public static InvalidOperationFeeException invalidOperationFee(OperationType type) {
		return new InvalidOperationFeeException(type);
	}

	public static PortfolioTimelineViolationException portfolioTimelineViolation(
			UUID accountId,
			Instant violatedAt,
			String detail
	) {
		return new PortfolioTimelineViolationException(accountId, violatedAt, detail);
	}

	public static DomainException missingMarketPrice(String message) {
		return badRequest("MISSING_MARKET_PRICE", message);
	}

	public static DomainException importBatchNotFound(UUID batchId) {
		return new DomainException("IMPORT_BATCH_NOT_FOUND", "Import batch not found: " + batchId, HttpStatus.NOT_FOUND.value());
	}

	public static DomainException importBatchNotConfirmable(String message) {
		return conflict("IMPORT_BATCH_NOT_CONFIRMABLE", message);
	}

	public static DomainException importBatchAlreadyConfirmed(UUID batchId) {
		return conflict("IMPORT_BATCH_ALREADY_CONFIRMED", "Import batch already confirmed: " + batchId);
	}

	public static DomainException importBatchTooLarge(int size, int max) {
		return badRequest(
				"IMPORT_BATCH_TOO_LARGE",
				"Import batch size " + size + " exceeds limit " + max
		);
	}

	public static DomainException invalidImportFile(String message) {
		return badRequest("INVALID_IMPORT_FILE", message);
	}

	public static DomainException importTimelineConflict(String message) {
		return conflict("IMPORT_TIMELINE_CONFLICT", message);
	}

	public static DomainException openingSnapshotInvalid(String message) {
		return badRequest("OPENING_SNAPSHOT_INVALID", message);
	}

	public static DomainException openingSnapshotDuplicateCurrency(CurrencyCode currency) {
		return badRequest(
				"OPENING_SNAPSHOT_DUPLICATE_CURRENCY",
				"Duplicate opening cash currency: " + currency
		);
	}

	public static DomainException openingSnapshotDuplicateInstrument(UUID instrumentId) {
		return badRequest(
				"OPENING_SNAPSHOT_DUPLICATE_INSTRUMENT",
				"Duplicate opening position instrument: " + instrumentId
		);
	}

	public static DomainException openingSnapshotCashInvalid(String message) {
		return badRequest("OPENING_SNAPSHOT_CASH_INVALID", message);
	}

	public static DomainException openingSnapshotPositionInvalid(String message) {
		return badRequest("OPENING_SNAPSHOT_POSITION_INVALID", message);
	}

	public static OperationNotAfterOpeningSnapshotException operationNotAfterOpeningSnapshot(
			UUID accountId,
			Instant operationOccurredAt,
			Instant snapshotEffectiveAt
	) {
		return new OperationNotAfterOpeningSnapshotException(
				accountId,
				operationOccurredAt,
				snapshotEffectiveAt
		);
	}

	public static PortfolioBeforeTrackingStartException portfolioBeforeTrackingStart(
			UUID accountId,
			Instant requestedAt,
			Instant trackingStart
	) {
		return new PortfolioBeforeTrackingStartException(accountId, requestedAt, trackingStart);
	}

	public static DomainException openingSnapshotRequiredByExistingHistory(String message) {
		return conflict("OPENING_SNAPSHOT_REQUIRED_BY_EXISTING_HISTORY", message);
	}
}
