package com.evinfraspace.CapitalTracker.tinvest.dto;

import java.util.UUID;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

public record LinkExternalAccountRequest(
		@NotBlank String externalAccountId,
		@NotNull UUID internalAccountId
) {
}
