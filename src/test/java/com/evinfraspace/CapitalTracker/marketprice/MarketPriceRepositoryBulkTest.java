package com.evinfraspace.CapitalTracker.marketprice;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import com.evinfraspace.CapitalTracker.portfolio.MarketPriceLookup;
import com.evinfraspace.CapitalTracker.support.PostgresTestcontainersConfiguration;

import tools.jackson.databind.ObjectMapper;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@Import(PostgresTestcontainersConfiguration.class)
class MarketPriceRepositoryBulkTest {

	@Autowired
	private WebApplicationContext webApplicationContext;

	@Autowired
	private MarketPriceRepository marketPriceRepository;

	@Autowired
	private ObjectMapper objectMapper;

	private MockMvc mockMvc;

	@BeforeEach
	void setUp() {
		mockMvc = MockMvcBuilders.webAppContextSetup(webApplicationContext).build();
	}

	@Test
	void bulkLoadReturnsPricesForMultipleInstrumentsWithoutPerIdLoop() throws Exception {
		UUID a = createInstrument("BULKA", "Bulk A", "STOCK", "RUB");
		UUID b = createInstrument("BULKB", "Bulk B", "STOCK", "RUB");
		createMarketPrice(a, "2024-01-01", "10");
		createMarketPrice(a, "2024-01-05", "12");
		createMarketPrice(b, "2024-01-03", "20");

		List<MarketPrice> prices = marketPriceRepository.findAllByInstrumentIdInAndPriceDateLessThanEqual(
				List.of(a, b),
				LocalDate.of(2024, 1, 10)
		);
		assertThat(prices).hasSize(3);

		MarketPriceLookup lookup = MarketPriceLookup.from(prices);
		assertThat(lookup.requireLatestOnOrBefore(a, LocalDate.of(2024, 1, 4)).getPrice())
				.isEqualByComparingTo("10");
		assertThat(lookup.requireLatestOnOrBefore(a, LocalDate.of(2024, 1, 5)).getPrice())
				.isEqualByComparingTo("12");
		assertThat(lookup.requireLatestOnOrBefore(b, LocalDate.of(2024, 1, 10)).getPrice())
				.isEqualByComparingTo("20");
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

	private void createMarketPrice(UUID instrumentId, String date, String price) throws Exception {
		mockMvc.perform(post("/api/market-prices")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "instrumentId": "%s",
								  "priceDate": "%s",
								  "price": %s,
								  "currency": "RUB",
								  "source": "MANUAL"
								}
								""".formatted(instrumentId, date, price)))
				.andExpect(status().isCreated());
	}
}
