package com.evinfraspace.CapitalTracker.common.error;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import org.springframework.http.HttpStatus;

/**
 * Instrument quantity would become negative after an operation.
 */
public class InsufficientPositionException extends DomainException {

	public InsufficientPositionException(
			UUID accountId,
			UUID instrumentId,
			BigDecimal required,
			BigDecimal available,
			Instant occurredAt
	) {
		super(
				"INSUFFICIENT_POSITION",
				"Insufficient position for account " + accountId
						+ ", instrument " + instrumentId
						+ ": required " + required
						+ ", available " + available
						+ ", operation date " + occurredAt,
				HttpStatus.CONFLICT.value()
		);
	}
}
