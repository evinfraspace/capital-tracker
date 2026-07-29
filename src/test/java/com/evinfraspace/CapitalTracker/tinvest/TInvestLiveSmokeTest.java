package com.evinfraspace.CapitalTracker.tinvest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;

import com.evinfraspace.CapitalTracker.support.PostgresTestcontainersConfiguration;
import com.evinfraspace.CapitalTracker.tinvest.application.TInvestAccountService;
import com.evinfraspace.CapitalTracker.tinvest.dto.TInvestAccountResponse;

/**
 * Optional live smoke against real T-Invest API.
 * Excluded from default Surefire run ({@code surefire.excludedGroups=live-t-invest}).
 * Enable with Maven profile:
 * {@code .\mvnw.cmd test -Pt-invest-live} with {@code T_INVEST_TOKEN} set.
 * Read-only only — no orders or transfers. Token is never logged.
 */
@SpringBootTest
@Import(PostgresTestcontainersConfiguration.class)
@TestPropertySource(properties = {
		"capital-tracker.t-invest.enabled=true",
		"capital-tracker.t-invest.token=${T_INVEST_TOKEN:}"
})
@Tag("live-t-invest")
class TInvestLiveSmokeTest {

	@Autowired
	private TInvestAccountService accountService;

	@Test
	void listAccountsReadOnly() {
		String token = System.getenv("T_INVEST_TOKEN");
		assumeTrue(token != null && !token.isBlank(), "T_INVEST_TOKEN not set");

		var accounts = accountService.listAccounts();
		assertThat(accounts).isNotNull();
		for (TInvestAccountResponse account : accounts) {
			assertThat(account.externalAccountId()).isNotBlank();
		}
	}
}
