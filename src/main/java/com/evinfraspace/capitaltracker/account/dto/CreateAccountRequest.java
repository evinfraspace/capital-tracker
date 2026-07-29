package com.evinfraspace.CapitalTracker.account.dto;

import com.evinfraspace.CapitalTracker.account.BrokerType;
import com.evinfraspace.CapitalTracker.common.CurrencyCode;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record CreateAccountRequest(
		@NotBlank @Size(max = 255) String name,
		@NotNull BrokerType broker,
		@NotNull CurrencyCode baseCurrency
) {
}
