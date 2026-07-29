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
@Table(name = "broker_external_account_link")
public class BrokerExternalAccountLink {

	@Id
	private UUID id;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 64)
	private ExternalBrokerSource source;

	@Column(name = "external_account_id", nullable = false, length = 128)
	private String externalAccountId;

	@Column(name = "internal_account_id", nullable = false)
	private UUID internalAccountId;

	@Column(name = "created_at", nullable = false)
	private Instant createdAt;

	protected BrokerExternalAccountLink() {
	}

	public BrokerExternalAccountLink(
			UUID id,
			ExternalBrokerSource source,
			String externalAccountId,
			UUID internalAccountId,
			Instant createdAt
	) {
		this.id = id;
		this.source = source;
		this.externalAccountId = externalAccountId;
		this.internalAccountId = internalAccountId;
		this.createdAt = createdAt;
	}

	public UUID getId() {
		return id;
	}

	public ExternalBrokerSource getSource() {
		return source;
	}

	public String getExternalAccountId() {
		return externalAccountId;
	}

	public UUID getInternalAccountId() {
		return internalAccountId;
	}

	public Instant getCreatedAt() {
		return createdAt;
	}
}
