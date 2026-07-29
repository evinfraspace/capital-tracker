package com.evinfraspace.CapitalTracker.tinvest.application;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import com.evinfraspace.CapitalTracker.common.error.DomainException;
import com.evinfraspace.CapitalTracker.tinvest.TInvestErrorCodes;

class TInvestDiscoveryErrorClassifierTest {

	@Test
	void fatalCodes() {
		assertThat(TInvestDiscoveryErrorClassifier.isFatalForDiscovery(
				TInvestErrorCodes.T_INVEST_AUTHENTICATION_FAILED)).isTrue();
		assertThat(TInvestDiscoveryErrorClassifier.isFatalForDiscovery(
				TInvestErrorCodes.T_INVEST_PERMISSION_DENIED)).isTrue();
		assertThat(TInvestDiscoveryErrorClassifier.isFatalForDiscovery(
				TInvestErrorCodes.T_INVEST_RATE_LIMITED)).isTrue();
		assertThat(TInvestDiscoveryErrorClassifier.isFatalForDiscovery(
				TInvestErrorCodes.T_INVEST_TIMEOUT)).isTrue();
		assertThat(TInvestDiscoveryErrorClassifier.isFatalForDiscovery(
				TInvestErrorCodes.T_INVEST_API_UNAVAILABLE)).isTrue();
	}

	@Test
	void localInstrumentCodesAreNotFatal() {
		assertThat(TInvestDiscoveryErrorClassifier.isFatalForDiscovery(
				TInvestErrorCodes.INSTRUMENT_NOT_FOUND)).isFalse();
		assertThat(TInvestDiscoveryErrorClassifier.isLocalInstrumentError(
				TInvestErrorCodes.INSTRUMENT_NOT_FOUND)).isTrue();
		assertThat(TInvestDiscoveryErrorClassifier.isLocalInstrumentError(
				TInvestErrorCodes.INSTRUMENT_RESPONSE_INVALID)).isTrue();
		assertThat(TInvestDiscoveryErrorClassifier.isLocalInstrumentError(
				TInvestErrorCodes.INSTRUMENT_UID_MISSING)).isTrue();
		assertThat(TInvestDiscoveryErrorClassifier.isLocalInstrumentError(
				TInvestErrorCodes.INSTRUMENT_FETCH_FAILED)).isTrue();
	}

	@Test
	void usesStructuredCodeNotMessage() {
		DomainException ex = new DomainException(
				TInvestErrorCodes.T_INVEST_AUTHENTICATION_FAILED,
				"something that looks like INSTRUMENT_NOT_FOUND",
				HttpStatus.UNAUTHORIZED.value()
		);
		assertThat(TInvestDiscoveryErrorClassifier.isFatalForDiscovery(ex)).isTrue();
		assertThat(TInvestDiscoveryErrorClassifier.isLocalInstrumentError(ex.getCode())).isFalse();
	}
}
