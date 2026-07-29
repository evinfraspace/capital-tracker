package com.evinfraspace.CapitalTracker.tinvest.application;

import com.evinfraspace.CapitalTracker.common.error.DomainException;
import com.evinfraspace.CapitalTracker.tinvest.TInvestErrorCodes;

/**
 * Separates instrument-local discovery failures from fatal API failures that must fail the whole run.
 * Classification uses structured error codes only — never exception message text.
 */
public final class TInvestDiscoveryErrorClassifier {

	private TInvestDiscoveryErrorClassifier() {
	}

	/**
	 * Fatal for the entire discovery run (operations or GetInstrumentBy).
	 * Must not be absorbed as per-UID {@code InstrumentFetchStatus.FAILED}.
	 */
	public static boolean isFatalForDiscovery(DomainException exception) {
		return exception != null && isFatalForDiscovery(exception.getCode());
	}

	public static boolean isFatalForDiscovery(String errorCode) {
		if (errorCode == null || errorCode.isBlank()) {
			return false;
		}
		return switch (errorCode) {
			case TInvestErrorCodes.T_INVEST_AUTHENTICATION_FAILED,
					TInvestErrorCodes.T_INVEST_PERMISSION_DENIED,
					TInvestErrorCodes.T_INVEST_RATE_LIMITED,
					TInvestErrorCodes.T_INVEST_TIMEOUT,
					TInvestErrorCodes.T_INVEST_API_UNAVAILABLE -> true;
			default -> false;
		};
	}

	/**
	 * Errors that may be stored on a single instrument snapshot while the run continues.
	 */
	public static boolean isLocalInstrumentError(String errorCode) {
		if (errorCode == null || errorCode.isBlank()) {
			return false;
		}
		return switch (errorCode) {
			case TInvestErrorCodes.INSTRUMENT_NOT_FOUND,
					TInvestErrorCodes.INSTRUMENT_UID_MISSING,
					TInvestErrorCodes.INSTRUMENT_RESPONSE_INVALID,
					TInvestErrorCodes.INSTRUMENT_FETCH_FAILED -> true;
			default -> false;
		};
	}
}
