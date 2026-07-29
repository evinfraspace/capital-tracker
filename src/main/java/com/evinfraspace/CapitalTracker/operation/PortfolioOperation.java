package com.evinfraspace.CapitalTracker.operation;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import com.evinfraspace.CapitalTracker.common.CurrencyCode;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "portfolio_operation")
public class PortfolioOperation {

	@Id
	private UUID id;

	@Column(name = "account_id", nullable = false)
	private UUID accountId;

	@Column(name = "instrument_id")
	private UUID instrumentId;

	@Column(name = "occurred_at", nullable = false)
	private Instant occurredAt;

	@Enumerated(EnumType.STRING)
	@Column(name = "operation_type", nullable = false, length = 32)
	private OperationType type;

	@Column(precision = 28, scale = 8)
	private BigDecimal quantity;

	@Column(name = "unit_price", precision = 28, scale = 8)
	private BigDecimal unitPrice;

	@Column(nullable = false, precision = 28, scale = 8)
	private BigDecimal amount;

	@Column(nullable = false, precision = 28, scale = 8)
	private BigDecimal fee;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 3)
	private CurrencyCode currency;

	@Column(name = "external_id", length = 128)
	private String externalId;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 64)
	private OperationSource source;

	@Column(name = "created_at", nullable = false)
	private Instant createdAt;

	/**
	 * Stable row order from an external import source. Null for manually created operations.
	 * Used as a timeline tie-breaker after {@code occurredAt}.
	 */
	@Column(name = "source_order")
	private Integer sourceOrder;

	@Column(name = "import_batch_id")
	private UUID importBatchId;

	protected PortfolioOperation() {
	}

	public PortfolioOperation(
			UUID id,
			UUID accountId,
			UUID instrumentId,
			Instant occurredAt,
			OperationType type,
			BigDecimal quantity,
			BigDecimal unitPrice,
			BigDecimal amount,
			BigDecimal fee,
			CurrencyCode currency,
			String externalId,
			OperationSource source,
			Instant createdAt
	) {
		this(id, accountId, instrumentId, occurredAt, type, quantity, unitPrice, amount, fee, currency,
				externalId, source, createdAt, null, null);
	}

	public PortfolioOperation(
			UUID id,
			UUID accountId,
			UUID instrumentId,
			Instant occurredAt,
			OperationType type,
			BigDecimal quantity,
			BigDecimal unitPrice,
			BigDecimal amount,
			BigDecimal fee,
			CurrencyCode currency,
			String externalId,
			OperationSource source,
			Instant createdAt,
			Integer sourceOrder,
			UUID importBatchId
	) {
		this.id = id;
		this.accountId = accountId;
		this.instrumentId = instrumentId;
		this.occurredAt = occurredAt;
		this.type = type;
		this.quantity = quantity;
		this.unitPrice = unitPrice;
		this.amount = amount;
		this.fee = fee;
		this.currency = currency;
		this.externalId = externalId;
		this.source = source;
		this.createdAt = createdAt;
		this.sourceOrder = sourceOrder;
		this.importBatchId = importBatchId;
	}

	public UUID getId() {
		return id;
	}

	public UUID getAccountId() {
		return accountId;
	}

	public UUID getInstrumentId() {
		return instrumentId;
	}

	public Instant getOccurredAt() {
		return occurredAt;
	}

	public OperationType getType() {
		return type;
	}

	public BigDecimal getQuantity() {
		return quantity;
	}

	public BigDecimal getUnitPrice() {
		return unitPrice;
	}

	public BigDecimal getAmount() {
		return amount;
	}

	public BigDecimal getFee() {
		return fee;
	}

	public CurrencyCode getCurrency() {
		return currency;
	}

	public String getExternalId() {
		return externalId;
	}

	public OperationSource getSource() {
		return source;
	}

	public Instant getCreatedAt() {
		return createdAt;
	}

	public Integer getSourceOrder() {
		return sourceOrder;
	}

	public UUID getImportBatchId() {
		return importBatchId;
	}
}
