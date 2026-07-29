package com.evinfraspace.CapitalTracker.account;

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
 * Broker investment account.
 *
 * <p>{@code baseCurrency} is the <b>reporting currency</b> of the account — the currency in which
 * the user wants to see a future FX-converted total valuation. It does <b>not</b> restrict which
 * currencies may appear in operations, cash balances, or instruments on the account.
 */
@Entity
@Table(name = "broker_account")
public class BrokerAccount {

	@Id
	private UUID id;

	@Column(nullable = false)
	private String name;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 64)
	private BrokerType broker;

	@Enumerated(EnumType.STRING)
	@Column(name = "base_currency", nullable = false, length = 3)
	private CurrencyCode baseCurrency;

	@Column(name = "created_at", nullable = false)
	private Instant createdAt;

	protected BrokerAccount() {
	}

	public BrokerAccount(UUID id, String name, BrokerType broker, CurrencyCode baseCurrency, Instant createdAt) {
		this.id = id;
		this.name = name;
		this.broker = broker;
		this.baseCurrency = baseCurrency;
		this.createdAt = createdAt;
	}

	public UUID getId() {
		return id;
	}

	public String getName() {
		return name;
	}

	public BrokerType getBroker() {
		return broker;
	}

	public CurrencyCode getBaseCurrency() {
		return baseCurrency;
	}

	public Instant getCreatedAt() {
		return createdAt;
	}
}
