package com.evinfraspace.CapitalTracker.tinvest.application.mapping;

import java.util.List;

import com.evinfraspace.CapitalTracker.operation.OperationType;
import com.evinfraspace.CapitalTracker.operationimport.NormalizedImportOperation;

/**
 * Expected mapping outcomes are values, not exceptions.
 */
public sealed interface TInvestMappingResult {

	String sourceOperationIdCandidate();

	record Mapped(
			String sourceOperationIdCandidate,
			List<NormalizedImportOperation> operations
	) implements TInvestMappingResult {
		public Mapped {
			operations = operations == null ? List.of() : List.copyOf(operations);
		}
	}

	record RequiresReview(
			String sourceOperationIdCandidate,
			OperationType suggestedType,
			String reason
	) implements TInvestMappingResult {
	}

	record Ignored(
			String sourceOperationIdCandidate,
			String reason
	) implements TInvestMappingResult {
	}

	record MappingError(
			String sourceOperationIdCandidate,
			String code,
			String message
	) implements TInvestMappingResult {
	}
}
