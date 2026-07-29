package com.evinfraspace.CapitalTracker.operationimport.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.evinfraspace.CapitalTracker.common.CurrencyCode;
import com.evinfraspace.CapitalTracker.operation.OperationSource;
import com.evinfraspace.CapitalTracker.operation.OperationType;
import com.evinfraspace.CapitalTracker.operationimport.ImportBatchStatus;
import com.evinfraspace.CapitalTracker.operationimport.ImportItemStatus;
import com.evinfraspace.CapitalTracker.operationimport.OperationImportBatch;
import com.evinfraspace.CapitalTracker.operationimport.OperationImportItem;

public record ImportBatchResponse(
		UUID id,
		UUID accountId,
		OperationSource source,
		ImportBatchStatus status,
		Instant createdAt,
		Instant confirmedAt,
		int totalItems,
		int newItems,
		int duplicateItems,
		int invalidItems,
		int conflictItems,
		boolean confirmable,
		String errorCode,
		String errorMessage,
		int importedItems,
		int skippedDuplicates,
		UUID openingSnapshotId,
		Long openingSnapshotVersion,
		List<ImportItemResponse> items
) {

	public static ImportBatchResponse from(OperationImportBatch batch, List<OperationImportItem> items) {
		int imported = (int) items.stream().filter(i -> i.getStatus() == ImportItemStatus.IMPORTED).count();
		int skipped = batch.getStatus() == ImportBatchStatus.CONFIRMED
				? batch.getDuplicateItems()
				: 0;
		return new ImportBatchResponse(
				batch.getId(),
				batch.getAccountId(),
				batch.getSource(),
				batch.getStatus(),
				batch.getCreatedAt(),
				batch.getConfirmedAt(),
				batch.getTotalItems(),
				batch.getNewItems(),
				batch.getDuplicateItems(),
				batch.getInvalidItems(),
				batch.getConflictItems(),
				batch.isConfirmable(),
				batch.getErrorCode(),
				batch.getErrorMessage(),
				imported,
				skipped,
				batch.getOpeningSnapshotId(),
				batch.getOpeningSnapshotVersion(),
				items.stream().map(ImportItemResponse::from).toList()
		);
	}

	public record ImportItemResponse(
			UUID id,
			int rowNumber,
			String sourceOperationId,
			int sourceOrder,
			Instant occurredAt,
			OperationType type,
			UUID instrumentId,
			String instrumentTicker,
			BigDecimal quantity,
			BigDecimal unitPrice,
			BigDecimal amount,
			BigDecimal accruedInterest,
			BigDecimal settlementAmount,
			BigDecimal fee,
			CurrencyCode currency,
			String parentSourceOperationId,
			ImportItemStatus status,
			String errorCode,
			String errorMessage,
			UUID createdPortfolioOperationId
	) {
		public static ImportItemResponse from(OperationImportItem item) {
			return from(item, null);
		}

		public static ImportItemResponse from(OperationImportItem item, String instrumentTicker) {
			return new ImportItemResponse(
					item.getId(),
					item.getRowNumber(),
					item.getSourceOperationId(),
					item.getSourceOrder(),
					item.getOccurredAt(),
					item.getType(),
					item.getInstrumentId(),
					instrumentTicker,
					item.getQuantity(),
					item.getUnitPrice(),
					item.getAmount(),
					item.getAccruedInterest(),
					item.getSettlementAmount(),
					item.getFee(),
					item.getCurrency(),
					item.getParentExternalId(),
					item.getStatus(),
					item.getErrorCode(),
					item.getErrorMessage(),
					item.getCreatedPortfolioOperationId()
			);
		}
	}
}
