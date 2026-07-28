package com.evinfraspace.CapitalTracker.common.error;

import org.springframework.http.HttpStatus;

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

	public static DomainException insufficientPosition(String message) {
		return conflict("INSUFFICIENT_POSITION", message);
	}

	public static DomainException missingMarketPrice(String message) {
		return badRequest("MISSING_MARKET_PRICE", message);
	}
}
