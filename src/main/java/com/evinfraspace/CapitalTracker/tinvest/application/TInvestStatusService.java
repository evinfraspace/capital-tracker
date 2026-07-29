package com.evinfraspace.CapitalTracker.tinvest.application;

import org.springframework.stereotype.Service;

import com.evinfraspace.CapitalTracker.config.CapitalTrackerProperties;
import com.evinfraspace.CapitalTracker.tinvest.dto.TInvestStatusResponse;

@Service
public class TInvestStatusService {

	private final CapitalTrackerProperties properties;

	public TInvestStatusService(CapitalTrackerProperties properties) {
		this.properties = properties;
	}

	public TInvestStatusResponse status() {
		CapitalTrackerProperties.TInvestProperties tInvest = properties.getTInvest();
		boolean enabled = tInvest.isEnabled();
		boolean tokenPresent = tInvest.isTokenPresent();
		boolean configured = enabled && tokenPresent;
		return new TInvestStatusResponse(
				enabled,
				configured,
				tInvest.getEnvironment(),
				tokenPresent
		);
	}
}
