package com.evinfraspace.CapitalTracker.tinvest.application;

import java.util.UUID;

import com.evinfraspace.CapitalTracker.operationimport.dto.ImportBatchResponse;
import com.evinfraspace.CapitalTracker.tinvest.application.mapping.TInvestMappingBatchResult;

public record TInvestImportPreviewResult(
		UUID discoveryRunId,
		ImportBatchResponse preview,
		TInvestMappingBatchResult mapping
) {
}
