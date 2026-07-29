package com.evinfraspace.CapitalTracker.operationimport.dto;

import java.time.Instant;
import java.util.UUID;

import com.evinfraspace.CapitalTracker.operation.OperationSource;
import com.evinfraspace.CapitalTracker.operationimport.ImportBatchStatus;
import com.evinfraspace.CapitalTracker.operationimport.OperationImportBatch;

/**
 * Lightweight import-session row for list endpoints. Does not include item details.
 */
public record OperationImportBatchSummary(
		UUID batchId,
		UUID accountId,
		String accountName,
		OperationSource source,
		ImportBatchStatus status,
		Instant createdAt,
		Instant confirmedAt,
		int totalItems,
		int newItems,
		int duplicateItems,
		int invalidItems,
		int conflictItems
) {

	public static OperationImportBatchSummary from(OperationImportBatch batch, String accountName) {
		return new OperationImportBatchSummary(
				batch.getId(),
				batch.getAccountId(),
				accountName,
				batch.getSource(),
				batch.getStatus(),
				batch.getCreatedAt(),
				batch.getConfirmedAt(),
				batch.getTotalItems(),
				batch.getNewItems(),
				batch.getDuplicateItems(),
				batch.getInvalidItems(),
				batch.getConflictItems()
		);
	}
}
