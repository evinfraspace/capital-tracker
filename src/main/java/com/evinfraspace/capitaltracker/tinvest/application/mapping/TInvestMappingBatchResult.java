package com.evinfraspace.CapitalTracker.tinvest.application.mapping;

import java.util.List;

import com.evinfraspace.CapitalTracker.operationimport.NormalizedImportBatch;

public record TInvestMappingBatchResult(
		List<TInvestMappingResult> results,
		NormalizedImportBatch batch,
		TInvestMappingStatistics statistics
) {
	public TInvestMappingBatchResult {
		results = results == null ? List.of() : List.copyOf(results);
	}
}
