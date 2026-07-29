package com.evinfraspace.CapitalTracker.tinvest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import com.evinfraspace.CapitalTracker.config.CapitalTrackerProperties;
import com.evinfraspace.CapitalTracker.support.PostgresTestcontainersConfiguration;

@SpringBootTest
@Import(PostgresTestcontainersConfiguration.class)
@TestPropertySource(properties = {
		"capital-tracker.t-invest.enabled=false",
		"capital-tracker.t-invest.token="
})
class TInvestDisabledConfigIntegrationTest {

	@Autowired
	private WebApplicationContext webApplicationContext;

	@Autowired
	private CapitalTrackerProperties properties;

	private MockMvc mockMvc;

	@BeforeEach
	void setUp() {
		mockMvc = MockMvcBuilders.webAppContextSetup(webApplicationContext).build();
	}

	@Test
	void appStartsDisabledWithoutToken() throws Exception {
		assertThat(properties.getTInvest().isEnabled()).isFalse();
		assertThat(properties.getTInvest().isTokenPresent()).isFalse();
		assertThat(properties.getTInvest().toString()).doesNotContain("token=");

		mockMvc.perform(get("/api/t-invest/status"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.enabled").value(false))
				.andExpect(jsonPath("$.configured").value(false))
				.andExpect(jsonPath("$.tokenPresent").value(false))
				.andExpect(jsonPath("$.token").doesNotExist());

		MvcResult page = mockMvc.perform(get("/t-invest"))
				.andExpect(status().isOk())
				.andExpect(view().name("t-invest"))
				.andReturn();
		assertThat(page.getResponse().getContentAsString()).doesNotContain("T_INVEST_TOKEN=");
	}

	@Test
	void accountsWhenDisabledReturnClearError() throws Exception {
		mockMvc.perform(get("/api/t-invest/accounts"))
				.andExpect(status().isServiceUnavailable())
				.andExpect(jsonPath("$.code").value(TInvestErrorCodes.T_INVEST_DISABLED));
	}
}
