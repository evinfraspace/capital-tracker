package com.evinfraspace.CapitalTracker.tinvest.domain;

import java.util.List;

public record TInvestOperationsPage(
		boolean hasNext,
		String nextCursor,
		List<TInvestOperationData> items
) {
}
