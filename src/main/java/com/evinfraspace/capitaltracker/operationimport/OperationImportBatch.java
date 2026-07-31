package com.evinfraspace.CapitalTracker.operationimport;

import java.time.Instant;
import java.util.UUID;

import com.evinfraspace.CapitalTracker.operation.OperationSource;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "operation_import_batch")
public class OperationImportBatch {

	@Id
	private UUID id;

	@Column(name = "account_id", nullable = false)
	private UUID accountId;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 64)
	private OperationSource source;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 32)
	private ImportBatchStatus status;

	@Column(name = "created_at", nullable = false)
	private Instant createdAt;

	@Column(name = "confirmed_at")
	private Instant confirmedAt;

	@Column(name = "total_items", nullable = false)
	private int totalItems;

	@Column(name = "new_items", nullable = false)
	private int newItems;

	@Column(name = "duplicate_items", nullable = false)
	private int duplicateItems;

	@Column(name = "invalid_items", nullable = false)
	private int invalidItems;

	@Column(name = "conflict_items", nullable = false)
	private int conflictItems;

	@Column(nullable = false)
	private boolean confirmable;

	@Column(name = "error_code", length = 64)
	private String errorCode;

	@Column(name = "error_message", length = 1024)
	private String errorMessage;

	@Column(name = "opening_snapshot_id")
	private UUID openingSnapshotId;

	@Column(name = "opening_snapshot_version")
	private Long openingSnapshotVersion;

	protected OperationImportBatch() {
	}

	public OperationImportBatch(
			UUID id,
			UUID accountId,
			OperationSource source,
			ImportBatchStatus status,
			Instant createdAt
	) {
		this.id = id;
		this.accountId = accountId;
		this.source = source;
		this.status = status;
		this.createdAt = createdAt;
		this.totalItems = 0;
		this.newItems = 0;
		this.duplicateItems = 0;
		this.invalidItems = 0;
		this.conflictItems = 0;
		this.confirmable = false;
	}

	public UUID getId() {
		return id;
	}

	public UUID getAccountId() {
		return accountId;
	}

	public OperationSource getSource() {
		return source;
	}

	public ImportBatchStatus getStatus() {
		return status;
	}

	public void setStatus(ImportBatchStatus status) {
		this.status = status;
	}

	public Instant getCreatedAt() {
		return createdAt;
	}

	public Instant getConfirmedAt() {
		return confirmedAt;
	}

	public void setConfirmedAt(Instant confirmedAt) {
		this.confirmedAt = confirmedAt;
	}

	public int getTotalItems() {
		return totalItems;
	}

	public void setTotalItems(int totalItems) {
		this.totalItems = totalItems;
	}

	public int getNewItems() {
		return newItems;
	}

	public void setNewItems(int newItems) {
		this.newItems = newItems;
	}

	public int getDuplicateItems() {
		return duplicateItems;
	}

	public void setDuplicateItems(int duplicateItems) {
		this.duplicateItems = duplicateItems;
	}

	public int getInvalidItems() {
		return invalidItems;
	}

	public void setInvalidItems(int invalidItems) {
		this.invalidItems = invalidItems;
	}

	public int getConflictItems() {
		return conflictItems;
	}

	public void setConflictItems(int conflictItems) {
		this.conflictItems = conflictItems;
	}

	public boolean isConfirmable() {
		return confirmable;
	}

	public void setConfirmable(boolean confirmable) {
		this.confirmable = confirmable;
	}

	public String getErrorCode() {
		return errorCode;
	}

	public void setErrorCode(String errorCode) {
		this.errorCode = errorCode;
	}

	public String getErrorMessage() {
		return errorMessage;
	}

	public void setErrorMessage(String errorMessage) {
		this.errorMessage = errorMessage;
	}

	public UUID getOpeningSnapshotId() {
		return openingSnapshotId;
	}

	public void setOpeningSnapshotId(UUID openingSnapshotId) {
		this.openingSnapshotId = openingSnapshotId;
	}

	public Long getOpeningSnapshotVersion() {
		return openingSnapshotVersion;
	}

	public void setOpeningSnapshotVersion(Long openingSnapshotVersion) {
		this.openingSnapshotVersion = openingSnapshotVersion;
	}

	public void refreshCounters(int newItems, int duplicateItems, int invalidItems, int conflictItems) {
		this.newItems = newItems;
		this.duplicateItems = duplicateItems;
		this.invalidItems = invalidItems;
		this.conflictItems = conflictItems;
		// Partial import: NEW rows can be confirmed even when INVALID/CONFLICT remain.
		// All-duplicate (or empty) batches stay confirmable as a no-op confirm.
		this.confirmable = newItems > 0 || (invalidItems == 0 && conflictItems == 0);
		if (this.confirmable) {
			this.errorCode = null;
			this.errorMessage = null;
		}
	}
}
