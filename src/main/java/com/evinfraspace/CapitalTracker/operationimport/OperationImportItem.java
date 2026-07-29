package com.evinfraspace.CapitalTracker.operationimport;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import com.evinfraspace.CapitalTracker.common.CurrencyCode;
import com.evinfraspace.CapitalTracker.operation.NormalizedOperationMoney;
import com.evinfraspace.CapitalTracker.operation.OperationType;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "operation_import_item")
public class OperationImportItem {

	@Id
	private UUID id;

	@Column(name = "batch_id", nullable = false)
	private UUID batchId;

	@Column(name = "row_number", nullable = false)
	private int rowNumber;

	@Column(name = "source_operation_id", nullable = false, length = 128)
	private String sourceOperationId;

	@Column(name = "source_order", nullable = false)
	private int sourceOrder;

	@Column(name = "occurred_at", nullable = false)
	private Instant occurredAt;

	@Enumerated(EnumType.STRING)
	@Column(name = "operation_type", nullable = false, length = 32)
	private OperationType type;

	@Column(name = "instrument_id")
	private UUID instrumentId;

	@Column(precision = 28, scale = 8)
	private BigDecimal quantity;

	@Column(name = "unit_price", precision = 28, scale = 8)
	private BigDecimal unitPrice;

	@Column(precision = 28, scale = 8)
	private BigDecimal amount;

	@Column(name = "accrued_interest", nullable = false, precision = 28, scale = 8)
	private BigDecimal accruedInterest;

	@Column(name = "settlement_amount", nullable = false, precision = 28, scale = 8)
	private BigDecimal settlementAmount;

	@Column(precision = 28, scale = 8)
	private BigDecimal fee;

	@Enumerated(EnumType.STRING)
	@Column(length = 3)
	private CurrencyCode currency;

	@Column(name = "parent_external_id", length = 128)
	private String parentExternalId;

	@Column(name = "raw_payload", columnDefinition = "text")
	private String rawPayload;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 32)
	private ImportItemStatus status;

	@Column(name = "error_code", length = 64)
	private String errorCode;

	@Column(name = "error_message", length = 1024)
	private String errorMessage;

	@Column(name = "created_portfolio_operation_id")
	private UUID createdPortfolioOperationId;

	protected OperationImportItem() {
	}

	public OperationImportItem(
			UUID id,
			UUID batchId,
			int rowNumber,
			String sourceOperationId,
			int sourceOrder,
			Instant occurredAt,
			OperationType type,
			UUID instrumentId,
			BigDecimal quantity,
			BigDecimal unitPrice,
			BigDecimal amount,
			BigDecimal fee,
			CurrencyCode currency,
			String rawPayload,
			ImportItemStatus status
	) {
		this(id, batchId, rowNumber, sourceOperationId, sourceOrder, occurredAt, type, instrumentId,
				quantity, unitPrice, amount, BigDecimal.ZERO,
				amount == null ? BigDecimal.ZERO : amount, fee, currency, null, rawPayload, status);
	}

	public OperationImportItem(
			UUID id,
			UUID batchId,
			int rowNumber,
			String sourceOperationId,
			int sourceOrder,
			Instant occurredAt,
			OperationType type,
			UUID instrumentId,
			BigDecimal quantity,
			BigDecimal unitPrice,
			BigDecimal amount,
			BigDecimal accruedInterest,
			BigDecimal settlementAmount,
			BigDecimal fee,
			CurrencyCode currency,
			String parentExternalId,
			String rawPayload,
			ImportItemStatus status
	) {
		this.id = id;
		this.batchId = batchId;
		this.rowNumber = rowNumber;
		this.sourceOperationId = sourceOperationId;
		this.sourceOrder = sourceOrder;
		this.occurredAt = occurredAt;
		this.type = type;
		this.instrumentId = instrumentId;
		this.quantity = quantity;
		this.unitPrice = unitPrice;
		this.amount = amount;
		this.accruedInterest = accruedInterest == null ? BigDecimal.ZERO : accruedInterest;
		this.settlementAmount = settlementAmount == null ? BigDecimal.ZERO : settlementAmount;
		this.fee = fee;
		this.currency = currency;
		this.parentExternalId = parentExternalId;
		this.rawPayload = rawPayload;
		this.status = status;
	}

	public UUID getId() {
		return id;
	}

	public UUID getBatchId() {
		return batchId;
	}

	public int getRowNumber() {
		return rowNumber;
	}

	public String getSourceOperationId() {
		return sourceOperationId;
	}

	public int getSourceOrder() {
		return sourceOrder;
	}

	public Instant getOccurredAt() {
		return occurredAt;
	}

	public OperationType getType() {
		return type;
	}

	public UUID getInstrumentId() {
		return instrumentId;
	}

	public BigDecimal getQuantity() {
		return quantity;
	}

	public void setQuantity(BigDecimal quantity) {
		this.quantity = quantity;
	}

	public BigDecimal getUnitPrice() {
		return unitPrice;
	}

	public void setUnitPrice(BigDecimal unitPrice) {
		this.unitPrice = unitPrice;
	}

	public BigDecimal getAmount() {
		return amount;
	}

	public void setAmount(BigDecimal amount) {
		this.amount = amount;
	}

	public BigDecimal getAccruedInterest() {
		return accruedInterest;
	}

	public void setAccruedInterest(BigDecimal accruedInterest) {
		this.accruedInterest = accruedInterest;
	}

	public BigDecimal getSettlementAmount() {
		return settlementAmount;
	}

	public void setSettlementAmount(BigDecimal settlementAmount) {
		this.settlementAmount = settlementAmount;
	}

	public BigDecimal getFee() {
		return fee;
	}

	public void setFee(BigDecimal fee) {
		this.fee = fee;
	}

	/**
	 * Applies the full monetary normalization result so preview storage matches confirm.
	 */
	public void applyNormalizedMoney(NormalizedOperationMoney money) {
		this.quantity = money.quantity();
		this.unitPrice = money.unitPrice();
		this.amount = money.amount();
		this.accruedInterest = money.accruedInterest();
		this.settlementAmount = money.settlementAmount();
		this.fee = money.fee();
	}

	public CurrencyCode getCurrency() {
		return currency;
	}

	public String getParentExternalId() {
		return parentExternalId;
	}

	public String getRawPayload() {
		return rawPayload;
	}

	public ImportItemStatus getStatus() {
		return status;
	}

	public void setStatus(ImportItemStatus status) {
		this.status = status;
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

	public UUID getCreatedPortfolioOperationId() {
		return createdPortfolioOperationId;
	}

	public void setCreatedPortfolioOperationId(UUID createdPortfolioOperationId) {
		this.createdPortfolioOperationId = createdPortfolioOperationId;
	}

	public void markError(ImportItemStatus status, String errorCode, String errorMessage) {
		this.status = status;
		this.errorCode = errorCode;
		this.errorMessage = truncate(errorMessage, 1024);
		this.createdPortfolioOperationId = null;
	}

	public void clearError() {
		this.errorCode = null;
		this.errorMessage = null;
	}

	private static String truncate(String value, int max) {
		if (value == null || value.length() <= max) {
			return value;
		}
		return value.substring(0, max);
	}
}
