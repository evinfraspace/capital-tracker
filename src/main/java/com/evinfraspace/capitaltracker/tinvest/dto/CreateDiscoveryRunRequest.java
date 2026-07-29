package com.evinfraspace.CapitalTracker.tinvest.dto;

import java.time.Instant;
import java.util.UUID;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

public record CreateDiscoveryRunRequest(
		@NotBlank String externalAccountId,
		UUID internalAccountId,
		@NotNull Instant from,
		@NotNull Instant to
) {
}
