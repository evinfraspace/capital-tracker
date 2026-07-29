package com.evinfraspace.CapitalTracker.tinvest.dto;

import com.evinfraspace.CapitalTracker.operation.OperationType;
import com.evinfraspace.CapitalTracker.tinvest.domain.MappingStatus;

public record OperationTypeSummaryResponse(
		String externalOperationType,
		long count,
		OperationType suggestedCapitalTrackerType,
		MappingStatus mappingStatus,
		String reviewReason
) {
}
