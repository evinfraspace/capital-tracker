package com.evinfraspace.CapitalTracker.tinvest.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import com.evinfraspace.CapitalTracker.operation.OperationType;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "t_invest_discovered_operation")
public class TInvestDiscoveredOperation {

	@Id
	private UUID id;

	@Column(name = "discovery_run_id", nullable = false)
	private UUID discoveryRunId;

	@Column(name = "page_number", nullable = false)
	private int pageNumber;

	@Column(name = "row_number", nullable = false)
	private int rowNumber;

	@Column(name = "cursor_value", length = 512)
	private String cursor;

	@Column(name = "api_operation_id", length = 128)
	private String apiOperationId;

	@Column(name = "parent_operation_id", length = 128)
	private String parentOperationId;

	@Column(name = "operation_type", nullable = false, length = 128)
	private String operationType;

	@Column(name = "api_operation_type_code")
	private Integer apiOperationTypeCode;

	@Column(length = 64)
	private String state;

	@Column(length = 1024)
	private String description;

	@Column(name = "occurred_at")
	private Instant occurredAt;

	@Column(name = "instrument_uid", length = 128)
	private String instrumentUid;

	@Column(name = "position_uid", length = 128)
	private String positionUid;

	@Column(length = 64)
	private String figi;

	@Column(length = 64)
	private String ticker;

	@Column(name = "class_code", length = 64)
	private String classCode;

	@Column(precision = 28, scale = 12)
	private BigDecimal payment;

	@Column(name = "payment_currency", length = 16)
	private String paymentCurrency;

	@Column(precision = 28, scale = 12)
	private BigDecimal price;

	@Column(name = "price_currency", length = 16)
	private String priceCurrency;

	@Column(precision = 28, scale = 12)
	private BigDecimal commission;

	@Column(name = "commission_currency", length = 16)
	private String commissionCurrency;

	@Column(name = "accrued_interest_amount", precision = 28, scale = 12)
	private BigDecimal accruedInterestAmount;

	@Column(name = "accrued_interest_currency", length = 16)
	private String accruedInterestCurrency;

	@Column(precision = 28, scale = 8)
	private BigDecimal quantity;

	@Column(name = "quantity_done", precision = 28, scale = 8)
	private BigDecimal quantityDone;

	/**
	 * Legacy collapsed currency for filter compatibility: prefers payment currency.
	 */
	@Column(length = 16)
	private String currency;

	@Column(name = "trade_numbers", length = 2048)
	private String tradeNumbers;

	@Column(name = "trade_count", nullable = false)
	private int tradeCount;

	@Column(name = "child_operation_count", nullable = false)
	private int childOperationCount;

	@Column(name = "discovered_instrument_id")
	private UUID discoveredInstrumentId;

	@Enumerated(EnumType.STRING)
	@Column(name = "mapping_status", nullable = false, length = 64)
	private MappingStatus mappingStatus;

	@Enumerated(EnumType.STRING)
	@Column(name = "suggested_capital_tracker_type", length = 32)
	private OperationType suggestedCapitalTrackerType;

	@Column(name = "mapping_message", length = 1024)
	private String mappingMessage;

	@Column(name = "raw_payload", columnDefinition = "TEXT")
	private String rawPayload;

	@Column(name = "raw_payload_truncated", nullable = false)
	private boolean rawPayloadTruncated;

	@Column(name = "stable_id_candidate", length = 128)
	private String stableIdCandidate;

	@Enumerated(EnumType.STRING)
	@Column(name = "stable_id_kind", nullable = false, length = 32)
	private StableIdKind stableIdKind;

	protected TInvestDiscoveredOperation() {
	}

	public TInvestDiscoveredOperation(
			UUID id,
			UUID discoveryRunId,
			int pageNumber,
			int rowNumber,
			String cursor,
			String apiOperationId,
			String parentOperationId,
			String operationType,
			Integer apiOperationTypeCode,
			String state,
			String description,
			Instant occurredAt,
			String instrumentUid,
			String positionUid,
			String figi,
			String ticker,
			String classCode,
			BigDecimal payment,
			String paymentCurrency,
			BigDecimal price,
			String priceCurrency,
			BigDecimal commission,
			String commissionCurrency,
			BigDecimal accruedInterestAmount,
			String accruedInterestCurrency,
			BigDecimal quantity,
			BigDecimal quantityDone,
			String currency,
			String tradeNumbers,
			int tradeCount,
			int childOperationCount,
			UUID discoveredInstrumentId,
			MappingStatus mappingStatus,
			OperationType suggestedCapitalTrackerType,
			String mappingMessage,
			String rawPayload,
			boolean rawPayloadTruncated,
			String stableIdCandidate,
			StableIdKind stableIdKind
	) {
		this.id = id;
		this.discoveryRunId = discoveryRunId;
		this.pageNumber = pageNumber;
		this.rowNumber = rowNumber;
		this.cursor = cursor;
		this.apiOperationId = apiOperationId;
		this.parentOperationId = parentOperationId;
		this.operationType = operationType;
		this.apiOperationTypeCode = apiOperationTypeCode;
		this.state = state;
		this.description = description;
		this.occurredAt = occurredAt;
		this.instrumentUid = instrumentUid;
		this.positionUid = positionUid;
		this.figi = figi;
		this.ticker = ticker;
		this.classCode = classCode;
		this.payment = payment;
		this.paymentCurrency = paymentCurrency;
		this.price = price;
		this.priceCurrency = priceCurrency;
		this.commission = commission;
		this.commissionCurrency = commissionCurrency;
		this.accruedInterestAmount = accruedInterestAmount;
		this.accruedInterestCurrency = accruedInterestCurrency;
		this.quantity = quantity;
		this.quantityDone = quantityDone;
		this.currency = currency;
		this.tradeNumbers = tradeNumbers;
		this.tradeCount = tradeCount;
		this.childOperationCount = childOperationCount;
		this.discoveredInstrumentId = discoveredInstrumentId;
		this.mappingStatus = mappingStatus;
		this.suggestedCapitalTrackerType = suggestedCapitalTrackerType;
		this.mappingMessage = mappingMessage;
		this.rawPayload = rawPayload;
		this.rawPayloadTruncated = rawPayloadTruncated;
		this.stableIdCandidate = stableIdCandidate;
		this.stableIdKind = stableIdKind;
	}

	public UUID getId() {
		return id;
	}

	public UUID getDiscoveryRunId() {
		return discoveryRunId;
	}

	public int getPageNumber() {
		return pageNumber;
	}

	public int getRowNumber() {
		return rowNumber;
	}

	public String getCursor() {
		return cursor;
	}

	public String getApiOperationId() {
		return apiOperationId;
	}

	public String getParentOperationId() {
		return parentOperationId;
	}

	public String getOperationType() {
		return operationType;
	}

	public Integer getApiOperationTypeCode() {
		return apiOperationTypeCode;
	}

	public String getState() {
		return state;
	}

	public String getDescription() {
		return description;
	}

	public Instant getOccurredAt() {
		return occurredAt;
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

	public BigDecimal getPayment() {
		return payment;
	}

	public String getPaymentCurrency() {
		return paymentCurrency;
	}

	public BigDecimal getPrice() {
		return price;
	}

	public String getPriceCurrency() {
		return priceCurrency;
	}

	public BigDecimal getCommission() {
		return commission;
	}

	public String getCommissionCurrency() {
		return commissionCurrency;
	}

	public BigDecimal getAccruedInterestAmount() {
		return accruedInterestAmount;
	}

	public String getAccruedInterestCurrency() {
		return accruedInterestCurrency;
	}

	public BigDecimal getQuantity() {
		return quantity;
	}

	public BigDecimal getQuantityDone() {
		return quantityDone;
	}

	public String getCurrency() {
		return currency;
	}

	public String getTradeNumbers() {
		return tradeNumbers;
	}

	public int getTradeCount() {
		return tradeCount;
	}

	public int getChildOperationCount() {
		return childOperationCount;
	}

	public UUID getDiscoveredInstrumentId() {
		return discoveredInstrumentId;
	}

	public MappingStatus getMappingStatus() {
		return mappingStatus;
	}

	public void setMappingStatus(MappingStatus mappingStatus) {
		this.mappingStatus = mappingStatus;
	}

	public OperationType getSuggestedCapitalTrackerType() {
		return suggestedCapitalTrackerType;
	}

	public void setSuggestedCapitalTrackerType(OperationType suggestedCapitalTrackerType) {
		this.suggestedCapitalTrackerType = suggestedCapitalTrackerType;
	}

	public String getMappingMessage() {
		return mappingMessage;
	}

	public void setMappingMessage(String mappingMessage) {
		this.mappingMessage = mappingMessage;
	}

	public String getRawPayload() {
		return rawPayload;
	}

	public boolean isRawPayloadTruncated() {
		return rawPayloadTruncated;
	}

	public String getStableIdCandidate() {
		return stableIdCandidate;
	}

	public StableIdKind getStableIdKind() {
		return stableIdKind;
	}
}
