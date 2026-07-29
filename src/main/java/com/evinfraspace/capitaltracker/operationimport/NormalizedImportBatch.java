package com.evinfraspace.CapitalTracker.operationimport;

import java.util.List;
import java.util.UUID;

import com.evinfraspace.CapitalTracker.operation.OperationSource;

/**
 * One import package for a single {@code BrokerAccount} and one {@link OperationSource}.
 */
public record NormalizedImportBatch(
		UUID accountId,
		OperationSource source,
		List<NormalizedImportOperation> operations
) {
}
