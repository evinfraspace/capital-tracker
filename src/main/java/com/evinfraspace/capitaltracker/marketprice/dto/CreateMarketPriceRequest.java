package com.evinfraspace.CapitalTracker.marketprice.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

import com.evinfraspace.CapitalTracker.common.CurrencyCode;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record CreateMarketPriceRequest(
		@NotNull UUID instrumentId,
		@NotNull LocalDate priceDate,
		@NotNull @DecimalMin(value = "0", inclusive = false) BigDecimal price,
		@NotNull CurrencyCode currency,
		@NotBlank @Size(max = 64) String source
) {
}
