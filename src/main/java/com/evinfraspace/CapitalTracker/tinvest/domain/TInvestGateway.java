package com.evinfraspace.CapitalTracker.tinvest.domain;

import java.time.Instant;
import java.util.List;

/**
 * Read-only gateway boundary. Implementations in infrastructure may use the official SDK;
 * application and web layers must not depend on protobuf/gRPC types.
 * <p>
 * {@link #API_MAX_PAGE_LIMIT} is the official GetOperationsByCursor page-size ceiling.
 * Callers must clamp requested limits; the SDK gateway also enforces the same ceiling.
 */
public interface TInvestGateway {

	/**
	 * Official T-Invest GetOperationsByCursor maximum {@code limit}.
	 */
	int API_MAX_PAGE_LIMIT = 1000;

	List<TInvestAccountData> getAccounts();

	/**
	 * Fetches a page of operations.
	 * <p>
	 * Period semantics at the gateway boundary: {@code fromInclusive} and {@code toExclusive}
	 * form a half-open interval {@code [fromInclusive, toExclusive)}. The SDK adapter converts
	 * {@code toExclusive} to the inclusive {@code to} expected by the T-Invest API
	 * (API {@code to} is treated as inclusive of that instant).
	 */
	TInvestOperationsPage getOperations(
			String externalAccountId,
			Instant fromInclusive,
			Instant toExclusive,
			String cursor,
			int limit
	);

	TInvestInstrumentData getInstrument(String instrumentUid);
}
