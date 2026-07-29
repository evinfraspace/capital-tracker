package com.evinfraspace.CapitalTracker.tinvest.dto;

/**
 * Integration status. Never includes the token or any fragment of it.
 */
public record TInvestStatusResponse(
		boolean enabled,
		boolean configured,
		String environment,
		boolean tokenPresent
) {
}
