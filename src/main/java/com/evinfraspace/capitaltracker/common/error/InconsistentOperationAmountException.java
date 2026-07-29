package com.evinfraspace.CapitalTracker.common.error;

import java.math.BigDecimal;

import org.springframework.http.HttpStatus;

/**
 * Client-supplied amount does not equal quantity × unitPrice for BUY/SELL.
 */
public class InconsistentOperationAmountException extends DomainException {

	public InconsistentOperationAmountException(BigDecimal provided, BigDecimal expected) {
		super(
				"INCONSISTENT_OPERATION_AMOUNT",
				"Amount must equal quantity × unitPrice: provided " + provided
						+ ", expected " + expected,
				HttpStatus.BAD_REQUEST.value()
		);
	}
}
