package com.evinfraspace.CapitalTracker.operation;

import java.math.BigDecimal;
import java.util.EnumSet;
import java.util.Set;
import java.util.UUID;

import com.evinfraspace.CapitalTracker.common.error.DomainExceptions;
import com.evinfraspace.CapitalTracker.operation.dto.CreateOperationRequest;

/**
 * Centralized field requirements and value checks per operation type.
 */
public final class OperationValidator {

	private static final Set<OperationType> INSTRUMENT_REQUIRED = EnumSet.of(
			OperationType.BUY,
			OperationType.SELL,
			OperationType.DIVIDEND,
			OperationType.COUPON,
			OperationType.REDEMPTION
	);

	private static final Set<OperationType> QUANTITY_AND_PRICE_REQUIRED = EnumSet.of(
			OperationType.BUY,
			OperationType.SELL,
			OperationType.REDEMPTION
	);

	private OperationValidator() {
	}

	public static void validate(CreateOperationRequest request) {
		OperationType type = request.type();
		requirePositiveAmount(request.amount());
		requireNonNegativeFee(request.fee());

		if (INSTRUMENT_REQUIRED.contains(type) && request.instrumentId() == null) {
			throw DomainExceptions.badRequest(
					"OPERATION_INSTRUMENT_REQUIRED",
					"Instrument is required for operation type " + type
			);
		}
		if (!INSTRUMENT_REQUIRED.contains(type) && request.instrumentId() != null
				&& type != OperationType.FEE && type != OperationType.TAX) {
			// FEE/TAX may optionally reference an instrument; DEPOSIT/WITHDRAWAL must not
			if (type == OperationType.DEPOSIT || type == OperationType.WITHDRAWAL) {
				throw DomainExceptions.badRequest(
						"OPERATION_INSTRUMENT_NOT_ALLOWED",
						"Instrument must not be set for operation type " + type
				);
			}
		}
		if ((type == OperationType.DEPOSIT || type == OperationType.WITHDRAWAL) && request.instrumentId() != null) {
			throw DomainExceptions.badRequest(
					"OPERATION_INSTRUMENT_NOT_ALLOWED",
					"Instrument must not be set for operation type " + type
			);
		}

		if (QUANTITY_AND_PRICE_REQUIRED.contains(type)) {
			requirePositive(request.quantity(), "quantity", type);
			requirePositive(request.unitPrice(), "unitPrice", type);
		} else {
			if (request.quantity() != null) {
				throw DomainExceptions.badRequest(
						"OPERATION_QUANTITY_NOT_ALLOWED",
						"Quantity must not be set for operation type " + type
				);
			}
			if (request.unitPrice() != null) {
				throw DomainExceptions.badRequest(
						"OPERATION_UNIT_PRICE_NOT_ALLOWED",
						"Unit price must not be set for operation type " + type
				);
			}
		}
	}

	public static boolean requiresInstrument(OperationType type) {
		return INSTRUMENT_REQUIRED.contains(type);
	}

	public static boolean affectsPosition(OperationType type) {
		return type == OperationType.BUY || type == OperationType.SELL || type == OperationType.REDEMPTION;
	}

	public static UUID requireInstrumentId(CreateOperationRequest request) {
		return request.instrumentId();
	}

	private static void requirePositiveAmount(BigDecimal amount) {
		if (amount == null || amount.signum() <= 0) {
			throw DomainExceptions.badRequest("OPERATION_AMOUNT_INVALID", "Amount must be positive");
		}
	}

	private static void requireNonNegativeFee(BigDecimal fee) {
		if (fee == null) {
			return;
		}
		if (fee.signum() < 0) {
			throw DomainExceptions.badRequest("OPERATION_FEE_INVALID", "Fee cannot be negative");
		}
	}

	private static void requirePositive(BigDecimal value, String field, OperationType type) {
		if (value == null || value.signum() <= 0) {
			throw DomainExceptions.badRequest(
					"OPERATION_" + field.toUpperCase() + "_REQUIRED",
					field + " must be positive for operation type " + type
			);
		}
	}
}
