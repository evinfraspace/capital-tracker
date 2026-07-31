package com.evinfraspace.CapitalTracker.tinvest.dto;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import jakarta.validation.constraints.NotNull;

public record SyncMarketPricesRequest(
		@NotNull LocalDate fromDate,
		@NotNull LocalDate toDate,
		List<UUID> instrumentIds
) {
}
