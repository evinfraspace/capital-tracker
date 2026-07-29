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

/**
 * Ledger entry for a broker account.
 *
 * <p>For BUY/SELL, {@code amount} is the trade notional ({@code quantity × unitPrice}).
 * {@code accruedInterest} (НКД) is added to form {@code settlementAmount}. Cash impact uses
 * settlement, not notional alone: BUY {@code −settlement − fee}, SELL {@code +settlement − fee}.
 *
 * <p>{@code parentExternalId} links a child operation (typically FEE) to a parent within the same
 * account+source namespace for duplicate-fee detection. It is not a T-Invest API parent id.
 */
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

	@Column(name = "accrued_interest", nullable = false, precision = 28, scale = 8)
	private BigDecimal accruedInterest;

	@Column(name = "settlement_amount", nullable = false, precision = 28, scale = 8)
	private BigDecimal settlementAmount;

	@Column(nullable = false, precision = 28, scale = 8)
	private BigDecimal fee;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 3)
	private CurrencyCode currency;

	@Column(name = "external_id", length = 128)
	private String externalId;

	/**
	 * Parent source operation id within the same account+source (import linkage).
	 * Stored as {@code parent_external_id}.
	 */
	@Column(name = "parent_external_id", length = 128)
	private String parentExternalId;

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

	/**
	 * Manual / legacy constructor: accrued interest = 0, settlement = amount, no parent.
	 */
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
		this(id, accountId, instrumentId, occurredAt, type, quantity, unitPrice, amount,
				BigDecimal.ZERO, amount, fee, currency, externalId, null, source, createdAt, null, null);
	}

	/**
	 * Import constructor without settlement fields: accrued interest = 0, settlement = amount.
	 */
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
		this(id, accountId, instrumentId, occurredAt, type, quantity, unitPrice, amount,
				BigDecimal.ZERO, amount, fee, currency, externalId, null, source, createdAt,
				sourceOrder, importBatchId);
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
			BigDecimal accruedInterest,
			BigDecimal settlementAmount,
			BigDecimal fee,
			CurrencyCode currency,
			String externalId,
			String parentExternalId,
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
		this.accruedInterest = accruedInterest == null ? BigDecimal.ZERO : accruedInterest;
		this.settlementAmount = settlementAmount;
		this.fee = fee;
		this.currency = currency;
		this.externalId = externalId;
		this.parentExternalId = parentExternalId;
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

	public BigDecimal getAccruedInterest() {
		return accruedInterest;
	}

	public BigDecimal getSettlementAmount() {
		return settlementAmount;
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

	public String getParentExternalId() {
		return parentExternalId;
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
