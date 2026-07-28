package com.evinfraspace.CapitalTracker.instrument;

import java.util.UUID;

import com.evinfraspace.CapitalTracker.common.CurrencyCode;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "instrument")
public class Instrument {

	@Id
	private UUID id;

	@Column(name = "external_id", length = 128)
	private String externalId;

	@Column(nullable = false, length = 64)
	private String ticker;

	@Column(nullable = false)
	private String name;

	@Enumerated(EnumType.STRING)
	@Column(name = "instrument_type", nullable = false, length = 32)
	private InstrumentType type;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 3)
	private CurrencyCode currency;

	protected Instrument() {
	}

	public Instrument(
			UUID id,
			String externalId,
			String ticker,
			String name,
			InstrumentType type,
			CurrencyCode currency
	) {
		this.id = id;
		this.externalId = externalId;
		this.ticker = ticker;
		this.name = name;
		this.type = type;
		this.currency = currency;
	}

	public UUID getId() {
		return id;
	}

	public String getExternalId() {
		return externalId;
	}

	public String getTicker() {
		return ticker;
	}

	public String getName() {
		return name;
	}

	public InstrumentType getType() {
		return type;
	}

	public CurrencyCode getCurrency() {
		return currency;
	}
}
