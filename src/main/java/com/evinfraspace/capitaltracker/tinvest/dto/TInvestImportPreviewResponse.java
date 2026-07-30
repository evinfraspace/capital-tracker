package com.evinfraspace.CapitalTracker.tinvest.dto;

import java.util.List;
import java.util.UUID;

import com.evinfraspace.CapitalTracker.operation.OperationType;
import com.evinfraspace.CapitalTracker.operationimport.dto.ImportBatchResponse;
import com.evinfraspace.CapitalTracker.tinvest.application.TInvestImportPreviewResult;
import com.evinfraspace.CapitalTracker.tinvest.application.mapping.TInvestMappingResult;
import com.evinfraspace.CapitalTracker.tinvest.application.mapping.TInvestMappingStatistics;

public record TInvestImportPreviewResponse(
		UUID discoveryRunId,
		ImportBatchResponse preview,
		TInvestMappingStatistics statistics,
		List<MappingOutcome> outcomes
) {

	public static TInvestImportPreviewResponse from(TInvestImportPreviewResult result) {
		return new TInvestImportPreviewResponse(
				result.discoveryRunId(),
				result.preview(),
				result.mapping().statistics(),
				result.mapping().results().stream().map(MappingOutcome::from).toList()
		);
	}

	public record MappingOutcome(
			String category,
			String sourceOperationIdCandidate,
			OperationType suggestedType,
			String reason,
			String errorCode,
			int outputRows
	) {
		private static MappingOutcome from(TInvestMappingResult result) {
			if (result instanceof TInvestMappingResult.Mapped mapped) {
				OperationType type = mapped.operations().isEmpty() ? null : mapped.operations().getFirst().type();
				return new MappingOutcome(
						"MAPPED", mapped.sourceOperationIdCandidate(), type, null, null, mapped.operations().size()
				);
			}
			if (result instanceof TInvestMappingResult.RequiresReview review) {
				return new MappingOutcome(
						"REQUIRES_REVIEW", review.sourceOperationIdCandidate(), review.suggestedType(),
						review.reason(), null, 0
				);
			}
			if (result instanceof TInvestMappingResult.Ignored ignored) {
				return new MappingOutcome(
						"IGNORED", ignored.sourceOperationIdCandidate(), null, ignored.reason(), null, 0
				);
			}
			TInvestMappingResult.MappingError error = (TInvestMappingResult.MappingError) result;
			return new MappingOutcome(
					"MAPPING_ERROR", error.sourceOperationIdCandidate(), null, error.message(), error.code(), 0
			);
		}
	}
}
