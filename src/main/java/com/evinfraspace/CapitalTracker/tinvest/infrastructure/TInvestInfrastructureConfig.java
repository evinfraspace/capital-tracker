package com.evinfraspace.CapitalTracker.tinvest.infrastructure;

import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import com.evinfraspace.CapitalTracker.config.CapitalTrackerProperties;
import com.evinfraspace.CapitalTracker.tinvest.domain.TInvestGateway;

@Configuration
public class TInvestInfrastructureConfig {

	@Bean
	@ConditionalOnMissingBean(TInvestGateway.class)
	TInvestGateway tInvestGateway(CapitalTrackerProperties properties) {
		CapitalTrackerProperties.TInvestProperties tInvest = properties.getTInvest();
		if (!tInvest.isEnabled()) {
			return DisabledTInvestGateway.disabled();
		}
		if (!tInvest.isTokenPresent()) {
			return DisabledTInvestGateway.tokenMissing();
		}
		return new SdkTInvestGateway(tInvest);
	}
}
