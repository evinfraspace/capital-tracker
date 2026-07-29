package com.evinfraspace.CapitalTracker.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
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
		assertThat(new BigDecimal(first.get("periodBaseline").asText())).isEqualByComparingTo("100000.00");
		assertThat(new BigDecimal(first.get("cumulativeNetExternalFlow").asText())).isEqualByComparingTo("0.00");
		assertThat(new BigDecimal(first.get("cumulativeNetExternalInvested").asText())).isEqualByComparingTo("0.00");
		assertThat(new BigDecimal(first.get("cumulativeInvestmentResult").asText())).isEqualByComparingTo("0.00");
		assertThat(last.get("date").asText()).isEqualTo("2024-01-15");
		assertThat(new BigDecimal(last.get("totalValue").asText())).isEqualByComparingTo("101000.00");
		assertThat(new BigDecimal(last.get("periodBaseline").asText())).isEqualByComparingTo("100000.00");
		assertThat(new BigDecimal(last.get("cumulativeNetExternalInvested").asText())).isEqualByComparingTo("0.00");
		assertThat(new BigDecimal(last.get("cumulativeInvestmentResult").asText())).isEqualByComparingTo("1000.00");
		assertThat(new BigDecimal(last.get("totalValue").asText())
				.subtract(new BigDecimal(last.get("periodBaseline").asText())))
				.isEqualByComparingTo(new BigDecimal(last.get("cumulativeInvestmentResult").asText()));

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
		assertThat(new BigDecimal(monthly.get("points").get(0).get("periodBaseline").asText()))
				.isEqualByComparingTo("100000.00");
		assertThat(new BigDecimal(monthly.get("points").get(0).get("cumulativeInvestmentResult").asText()))
				.isEqualByComparingTo("0.00");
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
						.param("externalId", "ui-dep-1"))
				.andExpect(status().is3xxRedirection())
				.andExpect(redirectedUrl("/operations"));

		mockMvc.perform(post("/operations")
						.contentType(MediaType.APPLICATION_FORM_URLENCODED)
						.param("accountId", accountId.toString())
						.param("occurredAt", "2024-07-01T11:00:00")
						.param("type", "WITHDRAWAL")
						.param("amount", "5000")
						.param("currency", "RUB"))
				.andExpect(status().isOk())
				.andExpect(view().name("operations"))
				.andExpect(model().attributeExists("errorMessage"))
				.andExpect(model().attribute("errorCode", "INSUFFICIENT_CASH"))
				.andExpect(content().string(org.hamcrest.Matchers.containsString("INSUFFICIENT_CASH")));
	}

	@Test
	void htmlOperationForm_hasNoSourceSelect_andSavesAsManual() throws Exception {
		UUID accountId = createAccount("Manual Form", "OTHER", "RUB");

		mockMvc.perform(get("/operations"))
				.andExpect(status().isOk())
				.andExpect(content().string(org.hamcrest.Matchers.not(
						org.hamcrest.Matchers.containsString("name=\"source\""))))
				.andExpect(content().string(org.hamcrest.Matchers.not(
						org.hamcrest.Matchers.containsString("id=\"source\""))));

		mockMvc.perform(post("/operations")
						.contentType(MediaType.APPLICATION_FORM_URLENCODED)
						.param("accountId", accountId.toString())
						.param("occurredAt", "2024-08-01T10:00:00")
						.param("type", "DEPOSIT")
						.param("amount", "1500")
						.param("currency", "RUB")
						.param("externalId", "html-manual-1"))
				.andExpect(status().is3xxRedirection())
				.andExpect(redirectedUrl("/operations"));

		MvcResult list = mockMvc.perform(get("/api/operations")
						.param("accountId", accountId.toString()))
				.andExpect(status().isOk())
				.andReturn();
		JsonNode ops = objectMapper.readTree(list.getResponse().getContentAsString());
		assertThat(ops.get(0).get("source").asText()).isEqualTo("MANUAL");
		assertThat(ops.get(0).get("externalId").asText()).isEqualTo("html-manual-1");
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
		assertThat(history.points().getFirst().periodBaseline()).isEqualByComparingTo("50000.00");
		assertThat(history.points().getFirst().cumulativeNetExternalInvested()).isEqualByComparingTo("0.00");
		assertThat(history.points().getFirst().cumulativeInvestmentResult()).isEqualByComparingTo("0.00");
		assertThat(result.getResponse().getContentAsString()).contains("PORTFOLIO_HISTORY");
		assertThat(result.getResponse().getContentAsString()).contains("Начальная дата оценки");
		assertThat(result.getResponse().getContentAsString())
				.contains("Изменение рассчитывается между состояниями портфеля на конец выбранных дней");
	}

	@Test
	void dashboardUsesPeriodBaselineChartLabel() throws Exception {
		UUID accountId = createAccount("Baseline Chart", "OTHER", "RUB");
		createOperation("""
				{
				  "accountId": "%s",
				  "occurredAt": "2024-01-05T10:00:00Z",
				  "type": "DEPOSIT",
				  "amount": 10000,
				  "currency": "RUB"
				}
				""".formatted(accountId));

		mockMvc.perform(get("/")
						.param("accountId", accountId.toString())
						.param("from", "2024-01-05")
						.param("to", "2024-01-06"))
				.andExpect(status().isOk())
				.andExpect(content().string(org.hamcrest.Matchers.containsString("portfolioChart")));

		String js = new String(
				java.util.Objects.requireNonNull(
						getClass().getResourceAsStream("/static/js/dashboard.js")
				).readAllBytes(),
				java.nio.charset.StandardCharsets.UTF_8
		);
		assertThat(js).contains("Капитал без результата периода");
		assertThat(js).contains("periodBaseline");
	}

	@Test
	void operationsPageShowsAccountNameNotOnlyUuid() throws Exception {
		UUID accountId = createAccount("Named Acc", "T_INVESTMENTS", "RUB");
		createOperation("""
				{
				  "accountId": "%s",
				  "occurredAt": "2024-03-01T10:00:00Z",
				  "type": "DEPOSIT",
				  "amount": 1000,
				  "currency": "RUB",
				  "externalId": "named-dep"
				}
				""".formatted(accountId));

		mockMvc.perform(get("/operations"))
				.andExpect(status().isOk())
				.andExpect(content().string(org.hamcrest.Matchers.containsString("Named Acc")))
				.andExpect(content().string(org.hamcrest.Matchers.containsString("T_INVESTMENTS")))
				.andExpect(content().string(org.hamcrest.Matchers.containsString("Europe/Helsinki")));
	}

	@Test
	void dashboardPositionsShowInstrumentName() throws Exception {
		UUID accountId = createAccount("Pos Acc", "OTHER", "RUB");
		UUID instrumentId = createInstrument("POSX", "Position Example", "STOCK", "RUB");
		createOperation("""
				{
				  "accountId": "%s",
				  "occurredAt": "2024-01-01T10:00:00Z",
				  "type": "DEPOSIT",
				  "amount": 10000,
				  "currency": "RUB"
				}
				""".formatted(accountId));
		createOperation("""
				{
				  "accountId": "%s",
				  "instrumentId": "%s",
				  "occurredAt": "2024-01-01T12:00:00Z",
				  "type": "BUY",
				  "quantity": 1,
				  "unitPrice": 1000,
				  "currency": "RUB"
				}
				""".formatted(accountId, instrumentId));
		createMarketPrice("""
				{
				  "instrumentId": "%s",
				  "priceDate": "2024-01-01",
				  "price": 1000,
				  "currency": "RUB",
				  "source": "MANUAL"
				}
				""".formatted(instrumentId));

		mockMvc.perform(get("/")
						.param("accountId", accountId.toString())
						.param("from", "2024-01-01")
						.param("to", "2024-01-01"))
				.andExpect(status().isOk())
				.andExpect(content().string(org.hamcrest.Matchers.containsString("POSX")))
				.andExpect(content().string(org.hamcrest.Matchers.containsString("Position Example")));
	}

	@Test
	void htmlOperationFormKeepsValuesAfterDomainError() throws Exception {
		UUID accountId = createAccount("Keep Form", "OTHER", "RUB");

		mockMvc.perform(post("/operations")
						.contentType(MediaType.APPLICATION_FORM_URLENCODED)
						.param("accountId", accountId.toString())
						.param("occurredAt", "2024-07-01T11:00:00")
						.param("type", "WITHDRAWAL")
						.param("amount", "5000")
						.param("currency", "RUB")
						.param("externalId", "keep-wd"))
				.andExpect(status().isOk())
				.andExpect(view().name("operations"))
				.andExpect(model().attributeExists("errorMessage"))
				.andExpect(model().attribute("errorCode", "INSUFFICIENT_CASH"))
				.andExpect(content().string(org.hamcrest.Matchers.containsString("5000")))
				.andExpect(content().string(org.hamcrest.Matchers.containsString("keep-wd")));
	}

	@Test
	void portfolioHistoryDepositIncreasesBaseline() throws Exception {
		UUID accountId = createAccount("Flow Acc", "OTHER", "RUB");
		createOperation("""
				{
				  "accountId": "%s",
				  "occurredAt": "2024-01-01T10:00:00Z",
				  "type": "DEPOSIT",
				  "amount": 100000,
				  "currency": "RUB",
				  "externalId": "base-dep"
				}
				""".formatted(accountId));
		createOperation("""
				{
				  "accountId": "%s",
				  "occurredAt": "2024-01-05T10:00:00Z",
				  "type": "DEPOSIT",
				  "amount": 5000,
				  "currency": "RUB",
				  "externalId": "extra-dep"
				}
				""".formatted(accountId));

		MvcResult result = mockMvc.perform(get("/api/portfolio/history")
						.param("accountId", accountId.toString())
						.param("from", "2024-01-01")
						.param("to", "2024-01-05")
						.param("interval", "DAY"))
				.andExpect(status().isOk())
				.andReturn();
		JsonNode points = objectMapper.readTree(result.getResponse().getContentAsString()).get("points");
		JsonNode first = points.get(0);
		JsonNode last = points.get(points.size() - 1);
		assertThat(new BigDecimal(first.get("periodBaseline").asText())).isEqualByComparingTo("100000.00");
		assertThat(new BigDecimal(last.get("periodBaseline").asText())).isEqualByComparingTo("105000.00");
		assertThat(new BigDecimal(last.get("cumulativeNetExternalFlow").asText())).isEqualByComparingTo("5000.00");
		assertThat(new BigDecimal(last.get("cumulativeInvestmentResult").asText())).isEqualByComparingTo("0.00");
	}

	@Test
	void portfolioHistoryNegativeInvestmentResult() throws Exception {
		UUID accountId = createAccount("Loss Acc", "OTHER", "RUB");
		UUID instrumentId = createInstrument("LOSS", "Loss Fund", "FUND", "RUB");
		createOperation("""
				{
				  "accountId": "%s",
				  "occurredAt": "2024-01-10T10:00:00Z",
				  "type": "DEPOSIT",
				  "amount": 10000,
				  "currency": "RUB"
				}
				""".formatted(accountId));
		createOperation("""
				{
				  "accountId": "%s",
				  "instrumentId": "%s",
				  "occurredAt": "2024-01-10T12:00:00Z",
				  "type": "BUY",
				  "quantity": 10,
				  "unitPrice": 1000,
				  "currency": "RUB"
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
				  "priceDate": "2024-01-12",
				  "price": 900,
				  "currency": "RUB",
				  "source": "MANUAL"
				}
				""".formatted(instrumentId));

		MvcResult result = mockMvc.perform(get("/api/portfolio/history")
						.param("accountId", accountId.toString())
						.param("from", "2024-01-10")
						.param("to", "2024-01-12")
						.param("interval", "DAY"))
				.andExpect(status().isOk())
				.andReturn();
		JsonNode last = objectMapper.readTree(result.getResponse().getContentAsString())
				.get("points").get(2);
		assertThat(new BigDecimal(last.get("totalValue").asText())).isEqualByComparingTo("9000.00");
		assertThat(new BigDecimal(last.get("periodBaseline").asText())).isEqualByComparingTo("10000.00");
		assertThat(new BigDecimal(last.get("cumulativeInvestmentResult").asText())).isEqualByComparingTo("-1000.00");
	}

	@Test
	void htmlLocalDateTimeUsesConfiguredZone() throws Exception {
		UUID accountId = createAccount("TZ Acc", "OTHER", "RUB");

		mockMvc.perform(post("/operations")
						.contentType(MediaType.APPLICATION_FORM_URLENCODED)
						.param("accountId", accountId.toString())
						.param("occurredAt", "2026-07-29T17:00:00")
						.param("type", "DEPOSIT")
						.param("amount", "2500")
						.param("currency", "RUB")
						.param("externalId", "tz-dep"))
				.andExpect(status().is3xxRedirection());

		MvcResult list = mockMvc.perform(get("/api/operations")
						.param("accountId", accountId.toString()))
				.andExpect(status().isOk())
				.andReturn();
		JsonNode ops = objectMapper.readTree(list.getResponse().getContentAsString());
		assertThat(ops.isArray()).isTrue();
		assertThat(ops.get(0).get("occurredAt").asText()).isEqualTo("2026-07-29T14:00:00Z");
	}

	@Test
	void operationsPageShowsSellSettlementDetails() throws Exception {
		UUID accountId = createAccount("Sell details UI", "OTHER", "RUB");
		UUID ofzId = createInstrument("OFZUI2", "OFZ UI Details", "BOND", "RUB");

		createOperation("""
				{
				  "accountId": "%s",
				  "occurredAt": "2025-04-01T09:00:00Z",
				  "type": "DEPOSIT",
				  "amount": 100000,
				  "currency": "RUB"
				}
				""".formatted(accountId));
		createOperation("""
				{
				  "accountId": "%s",
				  "instrumentId": "%s",
				  "occurredAt": "2025-04-01T10:00:00Z",
				  "type": "BUY",
				  "quantity": 44,
				  "unitPrice": 970.99,
				  "accruedInterest": 1247.84,
				  "fee": 0,
				  "currency": "RUB"
				}
				""".formatted(accountId, ofzId));
		createOperation("""
				{
				  "accountId": "%s",
				  "instrumentId": "%s",
				  "occurredAt": "2025-04-10T10:00:00Z",
				  "type": "SELL",
				  "quantity": 44,
				  "unitPrice": 970.99,
				  "accruedInterest": 1247.84,
				  "fee": 128.17,
				  "currency": "RUB"
				}
				""".formatted(accountId, ofzId));

		MvcResult page = mockMvc.perform(get("/operations"))
				.andExpect(status().isOk())
				.andExpect(view().name("operations"))
				.andExpect(content().string(org.hamcrest.Matchers.containsString("Settlement")))
				.andExpect(content().string(org.hamcrest.Matchers.containsString("Cash delta")))
				.andReturn();

		String normalized = page.getResponse().getContentAsString()
				.replace('\u00a0', ' ')
				.replace(" ", "")
				.replace(",", ".");
		assertThat(normalized).contains("42723.56");
		assertThat(normalized).contains("1247.84");
		assertThat(normalized).contains("43971.40");
		assertThat(normalized).contains("128.17");
		assertThat(normalized).contains("43843.23");
	}

	@Test
	void openingSnapshotPage_showsWarningText() throws Exception {
		String suffix = UUID.randomUUID().toString().substring(0, 8);
		UUID accountId = createAccount("UI open snap " + suffix, "OTHER", "RUB");

		mockMvc.perform(get("/accounts/{id}/opening-snapshot", accountId))
				.andExpect(status().isOk())
				.andExpect(view().name("opening-snapshot"))
				.andExpect(content().string(org.hamcrest.Matchers.containsString(
						"Начальный снимок не считается пополнением или покупкой"
				)));
	}

	@Test
	void dashboard_showsTrackingStartWhenSnapshotExists() throws Exception {
		String suffix = UUID.randomUUID().toString().substring(0, 8);
		UUID accountId = createAccount("UI open dash " + suffix, "OTHER", "RUB");

		mockMvc.perform(put("/api/accounts/{id}/opening-snapshot", accountId)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "effectiveAt": "2026-01-01T00:00:00Z",
								  "source": "MANUAL",
								  "cashBalances": [{"currency":"RUB","amount":1000}],
								  "positions": []
								}
								"""))
				.andExpect(status().isOk());

		mockMvc.perform(get("/").param("accountId", accountId.toString()))
				.andExpect(status().isOk())
				.andExpect(view().name("dashboard"))
				.andExpect(content().string(org.hamcrest.Matchers.containsString("Учёт ведётся с")));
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
