package com.evinfraspace.CapitalTracker.tinvest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import com.evinfraspace.CapitalTracker.marketprice.MarketPriceRepository;
import com.evinfraspace.CapitalTracker.support.PostgresTestcontainersConfiguration;
import com.evinfraspace.CapitalTracker.tinvest.domain.TInvestCandleData;
import com.evinfraspace.CapitalTracker.tinvest.dto.LinkInstrumentRequest;
import com.evinfraspace.CapitalTracker.tinvest.application.TInvestInstrumentLinkService;
import com.evinfraspace.CapitalTracker.tinvest.support.FakeTInvestGateway;

import tools.jackson.databind.ObjectMapper;

@SpringBootTest
@Import({PostgresTestcontainersConfiguration.class, TInvestMarketPriceSyncIntegrationTest.FakeGatewayConfig.class})
@TestPropertySource(properties = {
		"capital-tracker.t-invest.enabled=true",
		"capital-tracker.t-invest.token=test-token-not-real",
		"capital-tracker.time-zone=Europe/Helsinki"
})
class TInvestMarketPriceSyncIntegrationTest {

	@TestConfiguration
	static class FakeGatewayConfig {
		@Bean
		@Primary
		FakeTInvestGateway fakeTInvestGateway() {
			return new FakeTInvestGateway();
		}
	}

	@Autowired
	private WebApplicationContext webApplicationContext;

	@Autowired
	private ObjectMapper objectMapper;

	@Autowired
	private FakeTInvestGateway gateway;

	@Autowired
	private TInvestInstrumentLinkService instrumentLinkService;

	@Autowired
	private MarketPriceRepository marketPriceRepository;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	private MockMvc mockMvc;

	@BeforeEach
	void setUp() {
		mockMvc = MockMvcBuilders.webAppContextSetup(webApplicationContext).build();
		jdbcTemplate.update("DELETE FROM market_price");
		jdbcTemplate.update("DELETE FROM instrument_external_identifier");
		jdbcTemplate.update("DELETE FROM instrument");
		gateway.clear();
	}

	@Test
	void syncInsertsDailyClosesAndSkipsDuplicates() throws Exception {
		UUID instrumentId = createInstrument("SBER", "Sber", "STOCK", "RUB");
		instrumentLinkService.link(new LinkInstrumentRequest(
				"uid-sber", instrumentId, null, null, null, null, null
		));

		gateway.setCandles("uid-sber", List.of(
				new TInvestCandleData(Instant.parse("2026-01-10T00:00:00Z"), new BigDecimal("250.50"), true),
				new TInvestCandleData(Instant.parse("2026-01-11T00:00:00Z"), new BigDecimal("251.00"), true),
				new TInvestCandleData(Instant.parse("2026-01-12T00:00:00Z"), new BigDecimal("252.00"), false)
		));

		mockMvc.perform(post("/api/t-invest/market-prices/sync")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"fromDate":"2026-01-10","toDate":"2026-01-12"}
								"""))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.instrumentsRequested").value(1))
				.andExpect(jsonPath("$.instrumentsSynced").value(1))
				.andExpect(jsonPath("$.pricesInserted").value(2))
				.andExpect(jsonPath("$.pricesSkipped").value(0));

		assertThat(marketPriceRepository.findAll()).hasSize(2);
		assertThat(gateway.candlesFetchCount()).isGreaterThanOrEqualTo(1);
		assertThat(gateway.sawActiveTransactionDuringApiCall()).isFalse();

		mockMvc.perform(post("/api/t-invest/market-prices/sync")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"fromDate":"2026-01-10","toDate":"2026-01-12"}
								"""))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.pricesInserted").value(0))
				.andExpect(jsonPath("$.pricesSkipped").value(2));

		assertThat(marketPriceRepository.findAll()).hasSize(2);
	}

	@Test
	void syncRequiresLinkedInstruments() throws Exception {
		mockMvc.perform(post("/api/t-invest/market-prices/sync")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"fromDate":"2026-01-10","toDate":"2026-01-12"}
								"""))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("T_INVEST_NO_LINKED_INSTRUMENTS"));
	}

	private UUID createInstrument(String ticker, String name, String type, String currency) throws Exception {
		MvcResult result = mockMvc.perform(post("/api/instruments")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"ticker":"%s","name":"%s","type":"%s","currency":"%s"}
								""".formatted(ticker, name, type, currency)))
				.andExpect(status().isCreated())
				.andReturn();
		return UUID.fromString(objectMapper.readTree(result.getResponse().getContentAsString()).get("id").asText());
	}
}
