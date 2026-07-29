package com.evinfraspace.CapitalTracker.common.error;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import org.springframework.http.HttpStatus;

import com.evinfraspace.CapitalTracker.common.CurrencyCode;

/**
 * Cash balance in a specific currency would become negative (margin trading is out of MVP scope).
 * Positive balances in other currencies do not cover a shortfall.
 */
public class InsufficientCashException extends DomainException {

	public InsufficientCashException(
			UUID accountId,
			CurrencyCode currency,
			BigDecimal required,
			BigDecimal available,
			Instant occurredAt
	) {
		super(
				"INSUFFICIENT_CASH",
				"Insufficient cash for account " + accountId
						+ " in currency " + currency
						+ ": required " + required
						+ ", available " + available
						+ ", operation date " + occurredAt,
				HttpStatus.CONFLICT.value()
		);
	}
}
