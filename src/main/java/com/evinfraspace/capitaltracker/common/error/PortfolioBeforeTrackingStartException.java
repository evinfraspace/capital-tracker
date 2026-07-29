package com.evinfraspace.CapitalTracker.common.error;

import java.time.Instant;
import java.util.UUID;

import org.springframework.http.HttpStatus;

/**
 * Portfolio valuation, change, or history was requested before tracking start (opening snapshot).
 */
public class PortfolioBeforeTrackingStartException extends DomainException {

	private final UUID accountId;
	private final Instant requestedAt;
	private final Instant trackingStart;

	public PortfolioBeforeTrackingStartException(
			UUID accountId,
			Instant requestedAt,
			Instant trackingStart
	) {
		super(
				"PORTFOLIO_BEFORE_TRACKING_START",
				"Portfolio period or valuation at " + requestedAt
						+ " is before tracking start " + trackingStart
						+ " for account " + accountId,
				HttpStatus.CONFLICT.value()
		);
		this.accountId = accountId;
		this.requestedAt = requestedAt;
		this.trackingStart = trackingStart;
	}

	public UUID getAccountId() {
		return accountId;
	}

	public Instant getRequestedAt() {
		return requestedAt;
	}

	public Instant getTrackingStart() {
		return trackingStart;
	}
}
