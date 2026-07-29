package com.evinfraspace.CapitalTracker.common.error;

import com.evinfraspace.CapitalTracker.operation.OperationType;

import org.springframework.http.HttpStatus;

/**
 * Non-zero fee is not allowed for the given operation type.
 */
public class InvalidOperationFeeException extends DomainException {

	public InvalidOperationFeeException(OperationType type) {
		super(
				"INVALID_OPERATION_FEE",
				"Fee must be absent or zero for operation type " + type
						+ "; use a separate FEE operation for standalone commission",
				HttpStatus.BAD_REQUEST.value()
		);
	}
}
