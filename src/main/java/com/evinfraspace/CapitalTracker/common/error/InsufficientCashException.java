package com.evinfraspace.CapitalTracker.common.error;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import org.springframework.http.HttpStatus;

/**
 * Cash balance would become negative (margin trading is out of MVP scope).
 */
public class InsufficientCashException extends DomainException {

	public InsufficientCashException(
			UUID accountId,
			BigDecimal required,
			BigDecimal available,
			Instant occurredAt
	) {
		super(
				"INSUFFICIENT_CASH",
				"Insufficient cash for account " + accountId
						+ ": required " + required
						+ ", available " + available
						+ ", operation date " + occurredAt,
				HttpStatus.CONFLICT.value()
		);
	}
}
