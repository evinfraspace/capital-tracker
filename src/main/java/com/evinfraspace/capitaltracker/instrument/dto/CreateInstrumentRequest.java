package com.evinfraspace.CapitalTracker.instrument.dto;

import com.evinfraspace.CapitalTracker.common.CurrencyCode;
import com.evinfraspace.CapitalTracker.instrument.InstrumentType;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record CreateInstrumentRequest(
		@Size(max = 128) String externalId,
		@NotBlank @Size(max = 64) String ticker,
		@NotBlank @Size(max = 255) String name,
		@NotNull InstrumentType type,
		@NotNull CurrencyCode currency
) {
}
