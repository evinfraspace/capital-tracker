package com.evinfraspace.CapitalTracker.account.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.evinfraspace.CapitalTracker.account.OpeningSnapshotSource;
import com.evinfraspace.CapitalTracker.common.CurrencyCode;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

public record UpsertOpeningSnapshotRequest(
		@NotNull Instant effectiveAt,
		@NotNull OpeningSnapshotSource source,
		String note,
		@Valid List<CashBalanceRequest> cashBalances,
		@Valid List<PositionRequest> positions
) {
	public record CashBalanceRequest(
			@NotNull CurrencyCode currency,
			@NotNull BigDecimal amount
	) {
	}

	public record PositionRequest(
			@NotNull UUID instrumentId,
			@NotNull BigDecimal quantity,
			@NotNull BigDecimal valuationUnitPrice
	) {
	}
}
