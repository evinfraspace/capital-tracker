package com.evinfraspace.CapitalTracker.common.error;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import org.springframework.http.HttpStatus;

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
			BigDecimal required,
			BigDecimal available,
			Instant occurredAt
	) {
		return new InsufficientCashException(accountId, required, available, occurredAt);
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
}
