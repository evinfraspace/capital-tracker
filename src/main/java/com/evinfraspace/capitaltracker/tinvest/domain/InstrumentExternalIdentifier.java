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
@Table(name = "instrument_external_identifier")
public class InstrumentExternalIdentifier {

	@Id
	private UUID id;

	@Column(name = "instrument_id", nullable = false)
	private UUID instrumentId;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 64)
	private ExternalBrokerSource source;

	@Enumerated(EnumType.STRING)
	@Column(name = "identifier_type", nullable = false, length = 64)
	private ExternalIdentifierType identifierType;

	@Column(name = "identifier_value", nullable = false, length = 256)
	private String identifierValue;

	@Column(name = "created_at", nullable = false)
	private Instant createdAt;

	protected InstrumentExternalIdentifier() {
	}

	public InstrumentExternalIdentifier(
			UUID id,
			UUID instrumentId,
			ExternalBrokerSource source,
			ExternalIdentifierType identifierType,
			String identifierValue,
			Instant createdAt
	) {
		this.id = id;
		this.instrumentId = instrumentId;
		this.source = source;
		this.identifierType = identifierType;
		this.identifierValue = identifierValue;
		this.createdAt = createdAt;
	}

	public UUID getId() {
		return id;
	}

	public UUID getInstrumentId() {
		return instrumentId;
	}

	public ExternalBrokerSource getSource() {
		return source;
	}

	public ExternalIdentifierType getIdentifierType() {
		return identifierType;
	}

	public String getIdentifierValue() {
		return identifierValue;
	}

	public Instant getCreatedAt() {
		return createdAt;
	}
}
