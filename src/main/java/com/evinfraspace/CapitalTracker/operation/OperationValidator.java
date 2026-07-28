package com.evinfraspace.CapitalTracker.operation;

import java.math.BigDecimal;
import java.util.EnumSet;
import java.util.Set;
import java.util.UUID;

import com.evinfraspace.CapitalTracker.common.MoneyMath;
import com.evinfraspace.CapitalTracker.common.error.DomainExceptions;
import com.evinfraspace.CapitalTracker.operation.dto.CreateOperationRequest;

/**
 * Centralized field requirements and value checks per operation type.
 *
 * <p>{@code amount} meaning:
 * <ul>
 *   <li>{@code BUY}/{@code SELL}: trade notional = {@code quantity × unitPrice} (computed by server;
 *       fee is separate)</li>
 *   <li>other types: absolute monetary magnitude of the operation (always ≥ 0)</li>
 * </ul>
 *
 * <p>{@code fee} is allowed only for {@code BUY}, {@code SELL}, {@code DIVIDEND}, {@code COUPON},
 * {@code REDEMPTION}. For {@code DEPOSIT}/{@code WITHDRAWAL}/{@code FEE}/{@code TAX} fee must be
 * absent or zero; standalone commission is a {@code FEE} operation with the sum in {@code amount}.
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

	/** Types for which amount is derived as quantity × unitPrice. */
	private static final Set<OperationType> TRADE_AMOUNT_DERIVED = EnumSet.of(
			OperationType.BUY,
			OperationType.SELL
	);

	private static final Set<OperationType> FEE_ALLOWED = EnumSet.of(
			OperationType.BUY,
			OperationType.SELL,
			OperationType.DIVIDEND,
			OperationType.COUPON,
			OperationType.REDEMPTION
	);

	private OperationValidator() {
	}

	public static void validate(CreateOperationRequest request) {
		OperationType type = request.type();
		requireNonNegativeFee(request.fee());
		validateFeeAllowed(type, request.fee());

		if (INSTRUMENT_REQUIRED.contains(type) && request.instrumentId() == null) {
			throw DomainExceptions.badRequest(
					"OPERATION_INSTRUMENT_REQUIRED",
					"Instrument is required for operation type " + type
			);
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

		if (TRADE_AMOUNT_DERIVED.contains(type)) {
			BigDecimal expected = MoneyMath.multiplyMoney(request.quantity(), request.unitPrice());
			if (request.amount() != null) {
				BigDecimal provided = MoneyMath.money(request.amount());
				if (provided.compareTo(expected) != 0) {
					throw DomainExceptions.inconsistentOperationAmount(provided, expected);
				}
			}
		} else {
			requirePositiveAmount(request.amount());
		}
	}

	/**
	 * Resolves the amount stored for the operation. For BUY/SELL always returns quantity × unitPrice.
	 */
	public static BigDecimal resolveAmount(CreateOperationRequest request) {
		if (TRADE_AMOUNT_DERIVED.contains(request.type())) {
			return MoneyMath.multiplyMoney(request.quantity(), request.unitPrice());
		}
		return MoneyMath.money(request.amount());
	}

	public static boolean requiresInstrument(OperationType type) {
		return INSTRUMENT_REQUIRED.contains(type);
	}

	public static boolean affectsPosition(OperationType type) {
		return type == OperationType.BUY || type == OperationType.SELL || type == OperationType.REDEMPTION;
	}

	public static boolean allowsFee(OperationType type) {
		return FEE_ALLOWED.contains(type);
	}

	public static UUID requireInstrumentId(CreateOperationRequest request) {
		return request.instrumentId();
	}

	private static void validateFeeAllowed(OperationType type, BigDecimal fee) {
		if (fee == null || fee.signum() == 0) {
			return;
		}
		if (!FEE_ALLOWED.contains(type)) {
			throw DomainExceptions.invalidOperationFee(type);
		}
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
