package com.evinfraspace.CapitalTracker.operation;

/**
 * Source of the operation record. Import adapters map external feeds onto these values.
 * Deduplication key for imported rows: {@code accountId + source + externalId}.
 */
public enum OperationSource {
	MANUAL,
	GENERIC_JSON,
	T_INVESTMENTS,
	SBER_INVESTMENTS,
	OTHER
}
