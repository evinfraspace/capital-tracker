package com.evinfraspace.CapitalTracker.tinvest.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "t_invest_discovered_trade")
public class TInvestDiscoveredTrade {

	@Id
	private UUID id;

	@Column(name = "discovered_operation_id", nullable = false)
	private UUID discoveredOperationId;

	@Column(name = "source_index", nullable = false)
	private int sourceIndex;

	@Column(name = "trade_number", length = 128)
	private String tradeNumber;

	@Column(name = "occurred_at")
	private Instant occurredAt;

	@Column(precision = 28, scale = 8)
	private BigDecimal quantity;

	@Column(name = "price_amount", precision = 28, scale = 12)
	private BigDecimal priceAmount;

	@Column(name = "price_currency", length = 16)
	private String priceCurrency;

	@Column(name = "created_at", nullable = false)
	private Instant createdAt;

	protected TInvestDiscoveredTrade() {
	}

	public TInvestDiscoveredTrade(
			UUID id,
			UUID discoveredOperationId,
			int sourceIndex,
			String tradeNumber,
			Instant occurredAt,
			BigDecimal quantity,
			BigDecimal priceAmount,
			String priceCurrency,
			Instant createdAt
	) {
		this.id = id;
		this.discoveredOperationId = discoveredOperationId;
		this.sourceIndex = sourceIndex;
		this.tradeNumber = tradeNumber;
		this.occurredAt = occurredAt;
		this.quantity = quantity;
		this.priceAmount = priceAmount;
		this.priceCurrency = priceCurrency;
		this.createdAt = createdAt;
	}

	public UUID getId() {
		return id;
	}

	public UUID getDiscoveredOperationId() {
		return discoveredOperationId;
	}

	public int getSourceIndex() {
		return sourceIndex;
	}

	public String getTradeNumber() {
		return tradeNumber;
	}

	public Instant getOccurredAt() {
		return occurredAt;
	}

	public BigDecimal getQuantity() {
		return quantity;
	}

	public BigDecimal getPriceAmount() {
		return priceAmount;
	}

	public String getPriceCurrency() {
		return priceCurrency;
	}

	public Instant getCreatedAt() {
		return createdAt;
	}
}
