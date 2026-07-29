package com.evinfraspace.CapitalTracker.marketprice;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

import com.evinfraspace.CapitalTracker.common.CurrencyCode;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "market_price")
public class MarketPrice {

	@Id
	private UUID id;

	@Column(name = "instrument_id", nullable = false)
	private UUID instrumentId;

	@Column(name = "price_date", nullable = false)
	private LocalDate priceDate;

	@Column(nullable = false, precision = 28, scale = 8)
	private BigDecimal price;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 3)
	private CurrencyCode currency;

	@Column(nullable = false, length = 64)
	private String source;

	protected MarketPrice() {
	}

	public MarketPrice(
			UUID id,
			UUID instrumentId,
			LocalDate priceDate,
			BigDecimal price,
			CurrencyCode currency,
			String source
	) {
		this.id = id;
		this.instrumentId = instrumentId;
		this.priceDate = priceDate;
		this.price = price;
		this.currency = currency;
		this.source = source;
	}

	public UUID getId() {
		return id;
	}

	public UUID getInstrumentId() {
		return instrumentId;
	}

	public LocalDate getPriceDate() {
		return priceDate;
	}

	public BigDecimal getPrice() {
		return price;
	}

	public CurrencyCode getCurrency() {
		return currency;
	}

	public String getSource() {
		return source;
	}
}
