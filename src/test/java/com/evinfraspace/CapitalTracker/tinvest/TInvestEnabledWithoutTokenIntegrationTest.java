package com.evinfraspace.CapitalTracker.tinvest;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import com.evinfraspace.CapitalTracker.support.PostgresTestcontainersConfiguration;

@SpringBootTest
@Import(PostgresTestcontainersConfiguration.class)
@TestPropertySource(properties = {
		"capital-tracker.t-invest.enabled=true",
		"capital-tracker.t-invest.token="
})
class TInvestEnabledWithoutTokenIntegrationTest {

	@Autowired
	private WebApplicationContext webApplicationContext;

	private MockMvc mockMvc;

	@BeforeEach
	void setUp() {
		mockMvc = MockMvcBuilders.webAppContextSetup(webApplicationContext).build();
	}

	@Test
	void enabledWithoutTokenReturnsConfigurationError() throws Exception {
		mockMvc.perform(get("/api/t-invest/status"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.enabled").value(true))
				.andExpect(jsonPath("$.configured").value(false))
				.andExpect(jsonPath("$.tokenPresent").value(false));

		mockMvc.perform(get("/api/t-invest/accounts"))
				.andExpect(status().isServiceUnavailable())
				.andExpect(jsonPath("$.code").value(TInvestErrorCodes.T_INVEST_TOKEN_MISSING));
	}
}
