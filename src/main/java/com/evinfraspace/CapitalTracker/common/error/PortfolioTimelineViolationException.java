package com.evinfraspace.CapitalTracker.common.error;

import java.time.Instant;
import java.util.UUID;

import org.springframework.http.HttpStatus;

/**
 * Inserting an operation would invalidate a later point on the account timeline.
 */
public class PortfolioTimelineViolationException extends DomainException {

	public PortfolioTimelineViolationException(UUID accountId, Instant violatedAt, String detail) {
		super(
				"PORTFOLIO_TIMELINE_VIOLATION",
				"Operation would break portfolio timeline for account " + accountId
						+ " at " + violatedAt + ": " + detail,
				HttpStatus.CONFLICT.value()
		);
	}
}
