package com.evinfraspace.CapitalTracker.tinvest.domain;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "t_invest_discovery_run")
public class TInvestDiscoveryRun {

	@Id
	private UUID id;

	@Column(name = "external_account_id", nullable = false, length = 128)
	private String externalAccountId;

	@Column(name = "internal_account_id")
	private UUID internalAccountId;

	@Column(name = "period_from", nullable = false)
	private Instant periodFrom;

	@Column(name = "period_to", nullable = false)
	private Instant periodTo;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 32)
	private DiscoveryRunStatus status;

	@Column(name = "created_at", nullable = false)
	private Instant createdAt;

	@Column(name = "completed_at")
	private Instant completedAt;

	@Column(name = "pages_loaded", nullable = false)
	private int pagesLoaded;

	@Column(name = "operations_loaded", nullable = false)
	private int operationsLoaded;

	@Column(name = "mapped_operations", nullable = false)
	private int mappedOperations;

	@Column(name = "unsupported_operations", nullable = false)
	private int unsupportedOperations;

	@Column(name = "unresolved_instruments", nullable = false)
	private int unresolvedInstruments;

	@Column(name = "error_code", length = 64)
	private String errorCode;

	@Column(name = "error_message", length = 2048)
	private String errorMessage;

	protected TInvestDiscoveryRun() {
	}

	public TInvestDiscoveryRun(
			UUID id,
			String externalAccountId,
			UUID internalAccountId,
			Instant periodFrom,
			Instant periodTo,
			DiscoveryRunStatus status,
			Instant createdAt
	) {
		this.id = id;
		this.externalAccountId = externalAccountId;
		this.internalAccountId = internalAccountId;
		this.periodFrom = periodFrom;
		this.periodTo = periodTo;
		this.status = status;
		this.createdAt = createdAt;
		this.pagesLoaded = 0;
		this.operationsLoaded = 0;
		this.mappedOperations = 0;
		this.unsupportedOperations = 0;
		this.unresolvedInstruments = 0;
	}

	public UUID getId() {
		return id;
	}

	public String getExternalAccountId() {
		return externalAccountId;
	}

	public UUID getInternalAccountId() {
		return internalAccountId;
	}

	public Instant getPeriodFrom() {
		return periodFrom;
	}

	public Instant getPeriodTo() {
		return periodTo;
	}

	public DiscoveryRunStatus getStatus() {
		return status;
	}

	public void setStatus(DiscoveryRunStatus status) {
		this.status = status;
	}

	public Instant getCreatedAt() {
		return createdAt;
	}

	public Instant getCompletedAt() {
		return completedAt;
	}

	public void setCompletedAt(Instant completedAt) {
		this.completedAt = completedAt;
	}

	public int getPagesLoaded() {
		return pagesLoaded;
	}

	public void setPagesLoaded(int pagesLoaded) {
		this.pagesLoaded = pagesLoaded;
	}

	public int getOperationsLoaded() {
		return operationsLoaded;
	}

	public void setOperationsLoaded(int operationsLoaded) {
		this.operationsLoaded = operationsLoaded;
	}

	public int getMappedOperations() {
		return mappedOperations;
	}

	public void setMappedOperations(int mappedOperations) {
		this.mappedOperations = mappedOperations;
	}

	public int getUnsupportedOperations() {
		return unsupportedOperations;
	}

	public void setUnsupportedOperations(int unsupportedOperations) {
		this.unsupportedOperations = unsupportedOperations;
	}

	public int getUnresolvedInstruments() {
		return unresolvedInstruments;
	}

	public void setUnresolvedInstruments(int unresolvedInstruments) {
		this.unresolvedInstruments = unresolvedInstruments;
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
}
