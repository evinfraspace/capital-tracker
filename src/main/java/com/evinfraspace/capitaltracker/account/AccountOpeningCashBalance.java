package com.evinfraspace.CapitalTracker.account;

import java.math.BigDecimal;
import java.util.UUID;

import com.evinfraspace.CapitalTracker.common.CurrencyCode;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

@Entity
@Table(name = "account_opening_cash_balance")
public class AccountOpeningCashBalance {

	@Id
	private UUID id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "opening_snapshot_id", nullable = false)
	private AccountOpeningSnapshot openingSnapshot;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 3)
	private CurrencyCode currency;

	@Column(nullable = false, precision = 28, scale = 8)
	private BigDecimal amount;

	protected AccountOpeningCashBalance() {
	}

	public AccountOpeningCashBalance(
			UUID id,
			AccountOpeningSnapshot openingSnapshot,
			CurrencyCode currency,
			BigDecimal amount
	) {
		this.id = id;
		this.openingSnapshot = openingSnapshot;
		this.currency = currency;
		this.amount = amount;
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

	public CurrencyCode getCurrency() {
		return currency;
	}

	public BigDecimal getAmount() {
		return amount;
	}
}
