package com.evinfraspace.CapitalTracker.operationimport;

/**
 * Stable error codes for import rows and batch-level failures.
 */
public final class ImportErrorCodes {

	public static final String DUPLICATE_SOURCE_OPERATION_ID = "DUPLICATE_SOURCE_OPERATION_ID";
	public static final String UNKNOWN_INSTRUMENT = "UNKNOWN_INSTRUMENT";
	public static final String INVALID_OPERATION = "INVALID_OPERATION";
	public static final String INVALID_CURRENCY = "INVALID_CURRENCY";
	public static final String INSUFFICIENT_CASH = "INSUFFICIENT_CASH";
	public static final String INSUFFICIENT_POSITION = "INSUFFICIENT_POSITION";
	public static final String TIMELINE_VIOLATION = "TIMELINE_VIOLATION";
	public static final String DUPLICATE_EXISTING_OPERATION = "DUPLICATE_EXISTING_OPERATION";
	public static final String MISSING_SOURCE_OPERATION_ID = "MISSING_SOURCE_OPERATION_ID";
	public static final String INVALID_SOURCE_ORDER = "INVALID_SOURCE_ORDER";
	public static final String DUPLICATE_FEE_REPRESENTATION = "DUPLICATE_FEE_REPRESENTATION";
	public static final String INVALID_PARENT_REFERENCE = "INVALID_PARENT_REFERENCE";
	public static final String OPERATION_INSTRUMENT_CURRENCY_MISMATCH = "OPERATION_INSTRUMENT_CURRENCY_MISMATCH";
	public static final String OPERATION_SETTLEMENT_AMOUNT_INCONSISTENT = "OPERATION_SETTLEMENT_AMOUNT_INCONSISTENT";
	public static final String OPERATION_ACCRUED_INTEREST_INVALID = "OPERATION_ACCRUED_INTEREST_INVALID";
	public static final String OPERATION_ACCRUED_INTEREST_NOT_ALLOWED = "OPERATION_ACCRUED_INTEREST_NOT_ALLOWED";

	private ImportErrorCodes() {
	}
}
