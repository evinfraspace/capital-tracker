package com.evinfraspace.CapitalTracker.tinvest.application.mapping;

import java.util.Map;

import com.evinfraspace.CapitalTracker.operation.OperationType;

public record TInvestMappingStatistics(
		int inputOperations,
		int outputRows,
		int mapped,
		int requiresReview,
		int ignored,
		int mappingErrors,
		Map<OperationType, Integer> mappedByType,
		Map<String, Integer> reviewReasons,
		Map<String, Integer> errorCodes
) {
	public TInvestMappingStatistics {
		mappedByType = mappedByType == null ? Map.of() : Map.copyOf(mappedByType);
		reviewReasons = reviewReasons == null ? Map.of() : Map.copyOf(reviewReasons);
		errorCodes = errorCodes == null ? Map.of() : Map.copyOf(errorCodes);
	}
}
