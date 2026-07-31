package com.evinfraspace.CapitalTracker.tinvest.infrastructure;

import java.time.Instant;
import java.util.List;

import org.springframework.http.HttpStatus;

import com.evinfraspace.CapitalTracker.common.error.DomainException;
import com.evinfraspace.CapitalTracker.tinvest.TInvestErrorCodes;
import com.evinfraspace.CapitalTracker.tinvest.domain.TInvestAccountData;
import com.evinfraspace.CapitalTracker.tinvest.domain.TInvestCandleData;
import com.evinfraspace.CapitalTracker.tinvest.domain.TInvestGateway;
import com.evinfraspace.CapitalTracker.tinvest.domain.TInvestInstrumentData;
import com.evinfraspace.CapitalTracker.tinvest.domain.TInvestOperationsPage;

/**
 * Gateway used when integration is disabled or not configured for live calls.
 */
public final class DisabledTInvestGateway implements TInvestGateway {

	private final String code;
	private final String message;
	private final int httpStatus;

	public static DisabledTInvestGateway disabled() {
		return new DisabledTInvestGateway(
				TInvestErrorCodes.T_INVEST_DISABLED,
				"T-Invest integration is disabled",
				HttpStatus.SERVICE_UNAVAILABLE.value()
		);
	}

	public static DisabledTInvestGateway tokenMissing() {
		return new DisabledTInvestGateway(
				TInvestErrorCodes.T_INVEST_TOKEN_MISSING,
				"T-Invest integration is enabled but T_INVEST_TOKEN is missing",
				HttpStatus.SERVICE_UNAVAILABLE.value()
		);
	}

	private DisabledTInvestGateway(String code, String message, int httpStatus) {
		this.code = code;
		this.message = message;
		this.httpStatus = httpStatus;
	}

	@Override
	public List<TInvestAccountData> getAccounts() {
		throw error();
	}

	@Override
	public TInvestOperationsPage getOperations(
			String externalAccountId,
			java.time.Instant from,
			java.time.Instant to,
			String cursor,
			int limit
	) {
		throw error();
	}

	@Override
	public TInvestInstrumentData getInstrument(String instrumentUid) {
		throw error();
	}

	@Override
	public List<TInvestCandleData> getDailyCandles(
			String instrumentUid,
			Instant fromInclusive,
			Instant toExclusive
	) {
		throw error();
	}

	private DomainException error() {
		return new DomainException(code, message, httpStatus);
	}
}
