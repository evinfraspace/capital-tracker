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
@Table(name = "t_invest_discovered_instrument")
public class TInvestDiscoveredInstrument {

	@Id
	private UUID id;

	@Column(name = "discovery_run_id", nullable = false)
	private UUID discoveryRunId;

	@Column(name = "instrument_uid", nullable = false, length = 128)
	private String instrumentUid;

	@Column(name = "position_uid", length = 128)
	private String positionUid;

	@Column(length = 64)
	private String figi;

	@Column(length = 64)
	private String ticker;

	@Column(name = "class_code", length = 64)
	private String classCode;

	@Column(length = 512)
	private String name;

	@Column(name = "instrument_type", length = 64)
	private String instrumentType;

	@Column(length = 16)
	private String currency;

	private Integer lot;

	@Column(name = "trading_status", length = 128)
	private String tradingStatus;

	@Column(name = "api_trade_available_flag")
	private Boolean apiTradeAvailableFlag;

	@Column(name = "linked_internal_instrument_id")
	private UUID linkedInternalInstrumentId;

	@Enumerated(EnumType.STRING)
	@Column(name = "fetch_status", nullable = false, length = 32)
	private InstrumentFetchStatus fetchStatus;

	@Column(name = "fetch_error_code", length = 64)
	private String fetchErrorCode;

	@Column(name = "fetch_error_message", length = 1024)
	private String fetchErrorMessage;

	@Column(name = "created_at", nullable = false)
	private Instant createdAt;

	protected TInvestDiscoveredInstrument() {
	}

	public TInvestDiscoveredInstrument(
			UUID id,
			UUID discoveryRunId,
			String instrumentUid,
			String positionUid,
			String figi,
			String ticker,
			String classCode,
			String name,
			String instrumentType,
			String currency,
			Integer lot,
			String tradingStatus,
			Boolean apiTradeAvailableFlag,
			UUID linkedInternalInstrumentId,
			InstrumentFetchStatus fetchStatus,
			String fetchErrorCode,
			String fetchErrorMessage,
			Instant createdAt
	) {
		this.id = id;
		this.discoveryRunId = discoveryRunId;
		this.instrumentUid = instrumentUid;
		this.positionUid = positionUid;
		this.figi = figi;
		this.ticker = ticker;
		this.classCode = classCode;
		this.name = name;
		this.instrumentType = instrumentType;
		this.currency = currency;
		this.lot = lot;
		this.tradingStatus = tradingStatus;
		this.apiTradeAvailableFlag = apiTradeAvailableFlag;
		this.linkedInternalInstrumentId = linkedInternalInstrumentId;
		this.fetchStatus = fetchStatus;
		this.fetchErrorCode = fetchErrorCode;
		this.fetchErrorMessage = fetchErrorMessage;
		this.createdAt = createdAt;
	}

	public UUID getId() {
		return id;
	}

	public UUID getDiscoveryRunId() {
		return discoveryRunId;
	}

	public String getInstrumentUid() {
		return instrumentUid;
	}

	public String getPositionUid() {
		return positionUid;
	}

	public String getFigi() {
		return figi;
	}

	public String getTicker() {
		return ticker;
	}

	public String getClassCode() {
		return classCode;
	}

	public String getName() {
		return name;
	}

	public String getInstrumentType() {
		return instrumentType;
	}

	public String getCurrency() {
		return currency;
	}

	public Integer getLot() {
		return lot;
	}

	public String getTradingStatus() {
		return tradingStatus;
	}

	public Boolean getApiTradeAvailableFlag() {
		return apiTradeAvailableFlag;
	}

	public UUID getLinkedInternalInstrumentId() {
		return linkedInternalInstrumentId;
	}

	public void setLinkedInternalInstrumentId(UUID linkedInternalInstrumentId) {
		this.linkedInternalInstrumentId = linkedInternalInstrumentId;
	}

	public InstrumentFetchStatus getFetchStatus() {
		return fetchStatus;
	}

	public String getFetchErrorCode() {
		return fetchErrorCode;
	}

	public String getFetchErrorMessage() {
		return fetchErrorMessage;
	}

	public Instant getCreatedAt() {
		return createdAt;
	}
}
