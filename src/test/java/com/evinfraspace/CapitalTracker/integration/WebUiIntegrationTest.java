package com.evinfraspace.CapitalTracker.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

import java.math.BigDecimal;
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

import com.evinfraspace.CapitalTracker.portfolio.dto.PortfolioHistoryResponse;
import com.evinfraspace.CapitalTracker.support.PostgresTestcontainersConfiguration;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@SpringBootTest
@Import(PostgresTestcontainersConfiguration.class)
class WebUiIntegrationTest {

	@Autowired
	private WebApplicationContext webApplicationContext;

	@Autowired
	private ObjectMapper objectMapper;

	private MockMvc mockMvc;

	@BeforeEach
	void setUp() {
		mockMvc = MockMvcBuilders.webAppContextSetup(webApplicationContext).build();
	}

	@Test
	void dashboardLoads() throws Exception {
		mockMvc.perform(get("/"))
				.andExpect(status().isOk())
				.andExpect(view().name("dashboard"))
				.andExpect(content().string(org.hamcrest.Matchers.containsString("CapitalTracker")))
				.andExpect(model().attribute("calculated", false));
	}

	@Test
	void portfolioHistoryDailyAndMonthlyAggregation() throws Exception {
		UUID accountId = createAccount("History RUB", "OTHER", "RUB");
		createOperation("""
				{
				  "accountId": "%s",
				  "occurredAt": "2024-01-10T10:00:00Z",
				  "type": "DEPOSIT",
				  "amount": 100000,
				  "currency": "RUB",
				  "externalId": "hist-dep"
				}
				""".formatted(accountId));
		UUID instrumentId = createInstrument("HIST", "History Fund", "FUND", "RUB");
		createOperation("""
				{
				  "accountId": "%s",
				  "instrumentId": "%s",
				  "occurredAt": "2024-01-10T12:00:00Z",
				  "type": "BUY",
				  "quantity": 10,
				  "unitPrice": 1000,
				  "currency": "RUB",
				  "externalId": "hist-buy"
				}
				""".formatted(accountId, instrumentId));
		createMarketPrice("""
				{
				  "instrumentId": "%s",
				  "priceDate": "2024-01-10",
				  "price": 1000,
				  "currency": "RUB",
				  "source": "MANUAL"
				}
				""".formatted(instrumentId));
		createMarketPrice("""
				{
				  "instrumentId": "%s",
				  "priceDate": "2024-01-15",
				  "price": 1100,
				  "currency": "RUB",
				  "source": "MANUAL"
				}
				""".formatted(instrumentId));

		MvcResult dailyResult = mockMvc.perform(get("/api/portfolio/history")
						.param("accountId", accountId.toString())
						.param("from", "2024-01-10")
						.param("to", "2024-01-15")
						.param("interval", "DAY"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.interval").value("DAY"))
				.andExpect(jsonPath("$.points").isArray())
				.andReturn();

		JsonNode daily = objectMapper.readTree(dailyResult.getResponse().getContentAsString());
		assertThat(daily.get("points")).hasSize(6);
		JsonNode first = daily.get("points").get(0);
		JsonNode last = daily.get("points").get(5);
		assertThat(first.get("date").asText()).isEqualTo("2024-01-10");
		assertThat(new BigDecimal(first.get("totalValue").asText())).isEqualByComparingTo("100000.00");
		assertThat(new BigDecimal(first.get("cumulativeNetExternalInvested").asText())).isEqualByComparingTo("0.00");
		assertThat(new BigDecimal(first.get("cumulativeInvestmentResult").asText())).isEqualByComparingTo("0.00");
		assertThat(last.get("date").asText()).isEqualTo("2024-01-15");
		assertThat(new BigDecimal(last.get("totalValue").asText())).isEqualByComparingTo("101000.00");
		assertThat(new BigDecimal(last.get("cumulativeNetExternalInvested").asText())).isEqualByComparingTo("0.00");
		assertThat(new BigDecimal(last.get("cumulativeInvestmentResult").asText())).isEqualByComparingTo("1000.00");

		MvcResult monthlyResult = mockMvc.perform(get("/api/portfolio/history")
						.param("accountId", accountId.toString())
						.param("from", "2024-01-10")
						.param("to", "2024-03-15")
						.param("interval", "MONTH"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.interval").value("MONTH"))
				.andReturn();

		JsonNode monthly = objectMapper.readTree(monthlyResult.getResponse().getContentAsString());
		assertThat(monthly.get("points").size()).isGreaterThanOrEqualTo(2);
		assertThat(monthly.get("points").get(0).get("date").asText()).isEqualTo("2024-01-10");
		assertThat(monthly.get("points").get(monthly.get("points").size() - 1).get("date").asText())
				.isEqualTo("2024-03-15");
	}

	@Test
	void portfolioHistoryEmptyPortfolio() throws Exception {
		UUID accountId = createAccount("Empty hist", "OTHER", "RUB");
		mockMvc.perform(get("/api/portfolio/history")
						.param("accountId", accountId.toString())
						.param("from", "2024-01-01")
						.param("to", "2024-01-03")
						.param("interval", "DAY"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.points.length()").value(3))
				.andExpect(jsonPath("$.points[0].totalValue").value(0.0))
				.andExpect(jsonPath("$.points[2].cumulativeInvestmentResult").value(0.0));
	}

	@Test
	void portfolioHistoryInvalidRange() throws Exception {
		UUID accountId = createAccount("Bad range", "OTHER", "RUB");
		mockMvc.perform(get("/api/portfolio/history")
						.param("accountId", accountId.toString())
						.param("from", "2024-02-01")
						.param("to", "2024-01-01")
						.param("interval", "DAY"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_PERIOD"));

		mockMvc.perform(get("/api/portfolio/history")
						.param("accountId", accountId.toString())
						.param("from", "2020-01-01")
						.param("to", "2022-01-01")
						.param("interval", "DAY"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("HISTORY_RANGE_TOO_LARGE"));
	}

	@Test
	void htmlAccountValidationAndCreate() throws Exception {
		mockMvc.perform(post("/accounts")
						.contentType(MediaType.APPLICATION_FORM_URLENCODED)
						.param("name", "")
						.param("broker", "OTHER")
						.param("baseCurrency", "RUB"))
				.andExpect(status().isOk())
				.andExpect(view().name("accounts"))
				.andExpect(model().attributeHasFieldErrors("form", "name"));

		mockMvc.perform(post("/accounts")
						.contentType(MediaType.APPLICATION_FORM_URLENCODED)
						.param("name", "UI Account")
						.param("broker", "T_INVESTMENTS")
						.param("baseCurrency", "RUB"))
				.andExpect(status().is3xxRedirection())
				.andExpect(redirectedUrl("/accounts"));

		mockMvc.perform(get("/accounts"))
				.andExpect(status().isOk())
				.andExpect(content().string(org.hamcrest.Matchers.containsString("UI Account")));
	}

	@Test
	void htmlOperationCreateAndInsufficientCash() throws Exception {
		UUID accountId = createAccount("Cash Guard", "OTHER", "RUB");

		mockMvc.perform(post("/operations")
						.contentType(MediaType.APPLICATION_FORM_URLENCODED)
						.param("accountId", accountId.toString())
						.param("occurredAt", "2024-07-01T10:00:00")
						.param("type", "DEPOSIT")
						.param("amount", "1000")
						.param("currency", "RUB")
						.param("source", "MANUAL")
						.param("externalId", "ui-dep-1"))
				.andExpect(status().is3xxRedirection())
				.andExpect(redirectedUrl("/operations"));

		mockMvc.perform(post("/operations")
						.contentType(MediaType.APPLICATION_FORM_URLENCODED)
						.param("accountId", accountId.toString())
						.param("occurredAt", "2024-07-01T11:00:00")
						.param("type", "WITHDRAWAL")
						.param("amount", "5000")
						.param("currency", "RUB")
						.param("source", "MANUAL"))
				.andExpect(status().isOk())
				.andExpect(view().name("operations"))
				.andExpect(model().attributeExists("errorMessage"))
				.andExpect(model().attribute("errorCode", "INSUFFICIENT_CASH"))
				.andExpect(content().string(org.hamcrest.Matchers.containsString("INSUFFICIENT_CASH")));
	}

	@Test
	void dashboardRendersChartHistoryData() throws Exception {
		UUID accountId = createAccount("Chart Acc", "OTHER", "RUB");
		createOperation("""
				{
				  "accountId": "%s",
				  "occurredAt": "2024-01-05T10:00:00Z",
				  "type": "DEPOSIT",
				  "amount": 50000,
				  "currency": "RUB"
				}
				""".formatted(accountId));

		MvcResult result = mockMvc.perform(get("/")
						.param("accountId", accountId.toString())
						.param("from", "2024-01-05")
						.param("to", "2024-01-07"))
				.andExpect(status().isOk())
				.andExpect(view().name("dashboard"))
				.andExpect(model().attribute("calculated", true))
				.andExpect(model().attributeExists("history"))
				.andExpect(content().string(org.hamcrest.Matchers.containsString("portfolioChart")))
				.andReturn();

		PortfolioHistoryResponse history = (PortfolioHistoryResponse) result.getModelAndView().getModel().get("history");
		assertThat(history).isNotNull();
		assertThat(history.points()).hasSize(3);
		assertThat(history.points().getFirst().totalValue()).isEqualByComparingTo("50000.00");
		assertThat(history.points().getFirst().cumulativeNetExternalInvested()).isEqualByComparingTo("0.00");
		assertThat(result.getResponse().getContentAsString()).contains("PORTFOLIO_HISTORY");
	}

	private UUID createAccount(String name, String broker, String currency) throws Exception {
		MvcResult result = mockMvc.perform(post("/api/accounts")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"name":"%s","broker":"%s","baseCurrency":"%s"}
								""".formatted(name, broker, currency)))
				.andExpect(status().isCreated())
				.andReturn();
		return UUID.fromString(objectMapper.readTree(result.getResponse().getContentAsString()).get("id").asText());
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

	private void createOperation(String json) throws Exception {
		mockMvc.perform(post("/api/operations")
						.contentType(MediaType.APPLICATION_JSON)
						.content(json))
				.andExpect(status().isCreated());
	}

	private void createMarketPrice(String json) throws Exception {
		mockMvc.perform(post("/api/market-prices")
						.contentType(MediaType.APPLICATION_JSON)
						.content(json))
				.andExpect(status().isCreated());
	}
}
