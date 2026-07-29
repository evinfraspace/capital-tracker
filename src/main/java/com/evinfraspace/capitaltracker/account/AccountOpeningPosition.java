package com.evinfraspace.CapitalTracker.account;

import java.math.BigDecimal;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

@Entity
@Table(name = "account_opening_position")
public class AccountOpeningPosition {

	@Id
	private UUID id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "opening_snapshot_id", nullable = false)
	private AccountOpeningSnapshot openingSnapshot;

	@Column(name = "instrument_id", nullable = false)
	private UUID instrumentId;

	@Column(nullable = false, precision = 28, scale = 8)
	private BigDecimal quantity;

	@Column(name = "valuation_unit_price", nullable = false, precision = 28, scale = 8)
	private BigDecimal valuationUnitPrice;

	protected AccountOpeningPosition() {
	}

	public AccountOpeningPosition(
			UUID id,
			AccountOpeningSnapshot openingSnapshot,
			UUID instrumentId,
			BigDecimal quantity,
			BigDecimal valuationUnitPrice
	) {
		this.id = id;
		this.openingSnapshot = openingSnapshot;
		this.instrumentId = instrumentId;
		this.quantity = quantity;
		this.valuationUnitPrice = valuationUnitPrice;
	}

	public UUID getId() {
		return id;
	}

	public AccountOpeningSnapshot getOpeningSnapshot() {
		return openingSnapshot;
	}

	void setOpeningSnapshot(AccountOpeningSnapshot openingSnapshot) {
		this.openingSnapshot = openingSnapshot;
	}

	public UUID getInstrumentId() {
		return instrumentId;
	}

	public BigDecimal getQuantity() {
		return quantity;
	}

	public BigDecimal getValuationUnitPrice() {
		return valuationUnitPrice;
	}
}
