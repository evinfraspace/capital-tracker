package com.evinfraspace.CapitalTracker.operationimport;

import java.util.List;

import com.evinfraspace.CapitalTracker.common.error.DomainExceptions;
import com.evinfraspace.CapitalTracker.operation.OperationSource;
import com.evinfraspace.CapitalTracker.operationimport.dto.ImportPreviewRequest;

/**
 * Thin adapter: validated JSON DTO → {@link NormalizedImportBatch}. No financial logic.
 *
 * <p>Always sets {@link OperationSource#GENERIC_JSON}. Broker sources must not be supplied
 * through this public entry point.
 */
public final class GenericJsonImportAdapter {

	private GenericJsonImportAdapter() {
	}

	public static NormalizedImportBatch toNormalized(ImportPreviewRequest request) {
		if (request == null || request.operations() == null) {
			throw DomainExceptions.invalidImportFile("Import request must contain operations");
		}
		List<NormalizedImportOperation> operations = request.operations().stream()
				.map(GenericJsonImportAdapter::toNormalizedOperation)
				.toList();
		return new NormalizedImportBatch(request.accountId(), OperationSource.GENERIC_JSON, operations);
	}

	private static NormalizedImportOperation toNormalizedOperation(ImportPreviewRequest.ImportOperationRequest op) {
		if (op == null) {
			throw DomainExceptions.invalidImportFile("Import operation entry must not be null");
		}
		if (op.sourceOperationId() == null
				|| op.sourceOrder() == null
				|| op.occurredAt() == null
				|| op.type() == null
				|| op.currency() == null) {
			throw DomainExceptions.invalidImportFile(
					"Import operation is missing required fields: "
							+ "sourceOperationId, sourceOrder, occurredAt, type, currency"
			);
		}
		return new NormalizedImportOperation(
				op.sourceOperationId(),
				op.sourceOrder().intValue(),
				op.occurredAt(),
				op.type(),
				op.instrumentId(),
				op.quantity(),
				op.unitPrice(),
				op.amount(),
				op.fee(),
				op.currency(),
				op.rawPayload(),
				op.accruedInterest(),
				op.settlementAmount(),
				blankToNull(op.parentSourceOperationId())
		);
	}

	private static String blankToNull(String value) {
		if (value == null || value.isBlank()) {
			return null;
		}
		return value.trim();
	}
}
