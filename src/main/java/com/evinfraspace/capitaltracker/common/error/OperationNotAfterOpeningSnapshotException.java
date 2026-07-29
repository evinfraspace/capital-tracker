package com.evinfraspace.CapitalTracker.common.error;

import java.time.Instant;
import java.util.UUID;

import org.springframework.http.HttpStatus;

/**
 * Operation occurredAt must be strictly after the account opening snapshot effectiveAt.
 */
public class OperationNotAfterOpeningSnapshotException extends DomainException {

	private final UUID accountId;
	private final Instant operationOccurredAt;
	private final Instant snapshotEffectiveAt;

	public OperationNotAfterOpeningSnapshotException(
			UUID accountId,
			Instant operationOccurredAt,
			Instant snapshotEffectiveAt
	) {
		super(
				"OPERATION_NOT_AFTER_OPENING_SNAPSHOT",
				"Operation at " + operationOccurredAt
						+ " must be strictly after opening snapshot effectiveAt " + snapshotEffectiveAt
						+ " for account " + accountId,
				HttpStatus.CONFLICT.value()
		);
		this.accountId = accountId;
		this.operationOccurredAt = operationOccurredAt;
		this.snapshotEffectiveAt = snapshotEffectiveAt;
	}

	public UUID getAccountId() {
		return accountId;
	}

	public Instant getOperationOccurredAt() {
		return operationOccurredAt;
	}

	public Instant getSnapshotEffectiveAt() {
		return snapshotEffectiveAt;
	}
}
