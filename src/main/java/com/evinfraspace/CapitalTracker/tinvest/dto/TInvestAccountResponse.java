package com.evinfraspace.CapitalTracker.tinvest.dto;

import java.time.Instant;
import java.util.UUID;

public record TInvestAccountResponse(
		String externalAccountId,
		String name,
		String type,
		String status,
		Instant openedAt,
		Instant closedAt,
		boolean apiAvailable,
		String accessLevel,
		UUID linkedInternalAccountId,
		String linkedInternalAccountName
) {
}
