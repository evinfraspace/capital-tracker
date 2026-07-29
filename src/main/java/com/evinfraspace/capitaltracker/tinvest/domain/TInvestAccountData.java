package com.evinfraspace.CapitalTracker.tinvest.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/**
 * SDK-free account snapshot from T-Invest UsersService.GetAccounts.
 */
public record TInvestAccountData(
		String externalAccountId,
		String name,
		String type,
		String status,
		Instant openedAt,
		Instant closedAt,
		boolean apiAvailable,
		String accessLevel
) {
}
