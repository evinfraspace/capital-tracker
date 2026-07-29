package com.evinfraspace.CapitalTracker.web;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;

import com.evinfraspace.CapitalTracker.common.CurrencyCode;
import com.evinfraspace.CapitalTracker.operation.OperationSource;
import com.evinfraspace.CapitalTracker.operation.OperationType;
import com.evinfraspace.CapitalTracker.operation.dto.CreateOperationRequest;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * HTML form model for creating operations. Local date-time is interpreted in the configured app zone.
 * Source is always {@link OperationSource#MANUAL} — the form does not accept a client-chosen source.
 */
public class OperationForm {

	@NotNull
	private UUID accountId;
	private UUID instrumentId;
	@NotNull
	private LocalDateTime occurredAt;
	@NotNull
	private OperationType type;
	private BigDecimal quantity;
	private BigDecimal unitPrice;
	private BigDecimal amount;
	private BigDecimal fee;
	private BigDecimal accruedInterest;
	@NotNull
	private CurrencyCode currency;
	@Size(max = 128)
	private String externalId;

	public CreateOperationRequest toRequest(AppDateTimeSupport dateTimeSupport) {
		return new CreateOperationRequest(
				accountId,
				instrumentId,
				dateTimeSupport.toInstant(occurredAt),
				type,
				quantity,
				unitPrice,
				amount,
				fee,
				currency,
				blankToNull(externalId),
				OperationSource.MANUAL,
				accruedInterest,
				null
		);
	}

	private static String blankToNull(String value) {
		if (value == null || value.isBlank()) {
			return null;
		}
		return value.trim();
	}

	public UUID getAccountId() {
		return accountId;
	}

	public void setAccountId(UUID accountId) {
		this.accountId = accountId;
	}

	public UUID getInstrumentId() {
		return instrumentId;
	}

	public void setInstrumentId(UUID instrumentId) {
		this.instrumentId = instrumentId;
	}

	public LocalDateTime getOccurredAt() {
		return occurredAt;
	}

	public void setOccurredAt(LocalDateTime occurredAt) {
		this.occurredAt = occurredAt;
	}

	public OperationType getType() {
		return type;
	}

	public void setType(OperationType type) {
		this.type = type;
	}

	public BigDecimal getQuantity() {
		return quantity;
	}

	public void setQuantity(BigDecimal quantity) {
		this.quantity = quantity;
	}

	public BigDecimal getUnitPrice() {
		return unitPrice;
	}

	public void setUnitPrice(BigDecimal unitPrice) {
		this.unitPrice = unitPrice;
	}

	public BigDecimal getAmount() {
		return amount;
	}

	public void setAmount(BigDecimal amount) {
		this.amount = amount;
	}

	public BigDecimal getFee() {
		return fee;
	}

	public void setFee(BigDecimal fee) {
		this.fee = fee;
	}

	public BigDecimal getAccruedInterest() {
		return accruedInterest;
	}

	public void setAccruedInterest(BigDecimal accruedInterest) {
		this.accruedInterest = accruedInterest;
	}

	public CurrencyCode getCurrency() {
		return currency;
	}

	public void setCurrency(CurrencyCode currency) {
		this.currency = currency;
	}

	public String getExternalId() {
		return externalId;
	}

	public void setExternalId(String externalId) {
		this.externalId = externalId;
	}
}
