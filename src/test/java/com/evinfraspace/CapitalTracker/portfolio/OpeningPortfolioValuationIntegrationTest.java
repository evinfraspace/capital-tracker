package com.evinfraspace.CapitalTracker.portfolio;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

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

import com.evinfraspace.CapitalTracker.support.PostgresTestcontainersConfiguration;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@SpringBootTest
@Import(PostgresTestcontainersConfiguration.class)
class OpeningPortfolioValuationIntegrationTest {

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
	void valuationAtEffectiveAt_usesOpeningCashAndValuationUnitPrice() throws Exception {
		String suffix = UUID.randomUUID().toString().substring(0, 8);
		UUID accountId = createAccount("Val open at " + suffix, "OTHER", "RUB");
		UUID instrumentId = createInstrument("VOA" + suffix, "Val Open", "STOCK", "RUB");

		putSnapshot(accountId, """
				{
				  "effectiveAt": "2026-01-01T00:00:00Z",
				  "source": "MANUAL",
				  "cashBalances": [{"currency":"RUB","amount":80000}],
				  "positions": [{"instrumentId":"%s","quantity":44,"valuationUnitPrice":965.30}]
				}
				""".formatted(instrumentId));

		// No market price needed at tracking-start date — opening valuationUnitPrice is used.
		MvcResult result = mockMvc.perform(get("/api/portfolio/value")
						.param("accountId", accountId.toString())
						.param("date", "2026-01-01"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.valuationStatus").value("COMPLETE"))
				.andReturn();

		JsonNode value = objectMapper.readTree(result.getResponse().getContentAsString());
		assertThat(new BigDecimal(value.get("cashBalance").asText())).isEqualByComparingTo("80000.00");
		// 44 * 965.30 = 42473.20
		assertThat(new BigDecimal(value.get("positionsMarketValue").asText())).isEqualByComparingTo("42473.20");
		assertThat(new BigDecimal(value.get("totalValue").asText())).isEqualByComparingTo("122473.20");
	}

	@Test
	void afterOps_quantityIsOpeningPlusOps() throws Exception {
		String suffix = UUID.randomUUID().toString().substring(0, 8);
		UUID accountId = createAccount("Val open ops " + suffix, "OTHER", "RUB");
		UUID instrumentId = createInstrument("VOB" + suffix, "Val Ops", "STOCK", "RUB");

		putSnapshot(accountId, """
				{
				  "effectiveAt": "2026-01-01T00:00:00Z",
				  "source": "MANUAL",
				  "cashBalances": [{"currency":"RUB","amount":100000}],
				  "positions": [{"instrumentId":"%s","quantity":10,"valuationUnitPrice":1000}]
				}
				""".formatted(instrumentId));

		createOperation("""
				{
				  "accountId": "%s",
				  "instrumentId": "%s",
				  "occurredAt": "2026-01-05T10:00:00Z",
				  "type": "BUY",
				  "quantity": 5,
				  "unitPrice": 1000,
				  "amount": 5000,
				  "currency": "RUB",
				  "externalId": "val-buy-%s"
				}
				""".formatted(accountId, instrumentId, suffix));
		createOperation("""
				{
				  "accountId": "%s",
				  "instrumentId": "%s",
				  "occurredAt": "2026-01-06T10:00:00Z",
				  "type": "SELL",
				  "quantity": 3,
				  "unitPrice": 1100,
				  "amount": 3300,
				  "currency": "RUB",
				  "externalId": "val-sell-%s"
				}
				""".formatted(accountId, instrumentId, suffix));
		createMarketPrice("""
				{
				  "instrumentId": "%s",
				  "priceDate": "2026-01-10",
				  "price": 1200,
				  "currency": "RUB",
				  "source": "MANUAL"
				}
				""".formatted(instrumentId));

		MvcResult result = mockMvc.perform(get("/api/portfolio/value")
						.param("accountId", accountId.toString())
						.param("date", "2026-01-10"))
				.andExpect(status().isOk())
				.andReturn();

		JsonNode value = objectMapper.readTree(result.getResponse().getContentAsString());
		// qty 10+5-3 = 12; cash 100000-5000+3300 = 98300; MV 12*1200 = 14400; total 112700
		assertThat(new BigDecimal(value.get("cashBalance").asText())).isEqualByComparingTo("98300.00");
		assertThat(new BigDecimal(value.get("positionsMarketValue").asText())).isEqualByComparingTo("14400.00");
		assertThat(new BigDecimal(value.get("positions").get(0).get("quantity").asText()))
				.isEqualByComparingTo("12");
	}

	@Test
	void newerMarketPrice_beatsOpeningPrice() throws Exception {
		String suffix = UUID.randomUUID().toString().substring(0, 8);
		UUID accountId = createAccount("Val open mkt " + suffix, "OTHER", "RUB");
		UUID instrumentId = createInstrument("VOC" + suffix, "Val Mkt", "STOCK", "RUB");

		putSnapshot(accountId, """
				{
				  "effectiveAt": "2026-01-01T00:00:00Z",
				  "source": "MANUAL",
				  "cashBalances": [{"currency":"RUB","amount":1000}],
				  "positions": [{"instrumentId":"%s","quantity":10,"valuationUnitPrice":100}]
				}
				""".formatted(instrumentId));

		createMarketPrice("""
				{
				  "instrumentId": "%s",
				  "priceDate": "2026-01-15",
				  "price": 250,
				  "currency": "RUB",
				  "source": "MANUAL"
				}
				""".formatted(instrumentId));

		MvcResult atStart = mockMvc.perform(get("/api/portfolio/value")
						.param("accountId", accountId.toString())
						.param("date", "2026-01-01"))
				.andExpect(status().isOk())
				.andReturn();
		assertThat(new BigDecimal(
				objectMapper.readTree(atStart.getResponse().getContentAsString())
						.get("positionsMarketValue").asText()
		)).isEqualByComparingTo("1000.00");

		MvcResult later = mockMvc.perform(get("/api/portfolio/value")
						.param("accountId", accountId.toString())
						.param("date", "2026-01-15"))
				.andExpect(status().isOk())
				.andReturn();
		assertThat(new BigDecimal(
				objectMapper.readTree(later.getResponse().getContentAsString())
						.get("positionsMarketValue").asText()
		)).isEqualByComparingTo("2500.00");
	}

	@Test
	void openingCny_createsCnyBucket_andRubPlusCnyRequiresFx() throws Exception {
		String suffix = UUID.randomUUID().toString().substring(0, 8);
		UUID accountId = createAccount("Val open fx " + suffix, "OTHER", "RUB");

		putSnapshot(accountId, """
				{
				  "effectiveAt": "2026-01-01T00:00:00Z",
				  "source": "MANUAL",
				  "cashBalances": [
				    {"currency":"RUB","amount":10000},
				    {"currency":"CNY","amount":500}
				  ],
				  "positions": []
				}
				""");

		MvcResult result = mockMvc.perform(get("/api/portfolio/value")
						.param("accountId", accountId.toString())
						.param("date", "2026-01-01"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.valuationStatus").value("FX_REQUIRED"))
				.andExpect(jsonPath("$.totalValue").value(org.hamcrest.Matchers.nullValue()))
				.andReturn();

		JsonNode value = objectMapper.readTree(result.getResponse().getContentAsString());
		assertThat(value.get("currencyBuckets")).hasSize(2);
		assertThat(value.get("unconvertedCurrencies").toString()).contains("CNY");
	}

	@Test
	void changeFromTrackingStart_openingNotInDeposits_startValueIsOpeningValuation() throws Exception {
		String suffix = UUID.randomUUID().toString().substring(0, 8);
		UUID accountId = createAccount("Val open chg " + suffix, "OTHER", "RUB");
		UUID instrumentId = createInstrument("VOD" + suffix, "Val Chg", "STOCK", "RUB");

		putSnapshot(accountId, """
				{
				  "effectiveAt": "2026-01-01T00:00:00Z",
				  "source": "MANUAL",
				  "cashBalances": [{"currency":"RUB","amount":80000}],
				  "positions": [{"instrumentId":"%s","quantity":10,"valuationUnitPrice":1000}]
				}
				""".formatted(instrumentId));

		createMarketPrice("""
				{
				  "instrumentId": "%s",
				  "priceDate": "2026-01-15",
				  "price": 1100,
				  "currency": "RUB",
				  "source": "MANUAL"
				}
				""".formatted(instrumentId));

		MvcResult changeResult = mockMvc.perform(get("/api/portfolio/change")
						.param("accountId", accountId.toString())
						.param("from", "2026-01-01")
						.param("to", "2026-01-15"))
				.andExpect(status().isOk())
				.andReturn();

		JsonNode change = objectMapper.readTree(changeResult.getResponse().getContentAsString());
		// start = 80000 + 10*1000 = 90000; end = 80000 + 10*1100 = 91000
		assertThat(new BigDecimal(change.get("startValue").asText())).isEqualByComparingTo("90000.00");
		assertThat(new BigDecimal(change.get("endValue").asText())).isEqualByComparingTo("91000.00");
		assertThat(new BigDecimal(change.get("deposits").asText())).isEqualByComparingTo("0.00");
		assertThat(new BigDecimal(change.get("withdrawals").asText())).isEqualByComparingTo("0.00");
		assertThat(new BigDecimal(change.get("investmentResult").asText())).isEqualByComparingTo("1000.00");
	}

	@Test
	void changeAndHistoryBeforeEffectiveAt_rejected() throws Exception {
		String suffix = UUID.randomUUID().toString().substring(0, 8);
		UUID accountId = createAccount("Val open before " + suffix, "OTHER", "RUB");

		putSnapshot(accountId, """
				{
				  "effectiveAt": "2026-01-01T00:00:00Z",
				  "source": "MANUAL",
				  "cashBalances": [{"currency":"RUB","amount":1000}],
				  "positions": []
				}
				""");

		mockMvc.perform(get("/api/portfolio/change")
						.param("accountId", accountId.toString())
						.param("from", "2025-12-01")
						.param("to", "2026-01-15"))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("PORTFOLIO_BEFORE_TRACKING_START"));

		mockMvc.perform(get("/api/portfolio/history")
						.param("accountId", accountId.toString())
						.param("from", "2025-12-15")
						.param("to", "2026-01-05")
						.param("interval", "DAY"))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("PORTFOLIO_BEFORE_TRACKING_START"));

		mockMvc.perform(get("/api/portfolio/value")
						.param("accountId", accountId.toString())
						.param("date", "2025-12-31"))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("PORTFOLIO_BEFORE_TRACKING_START"));
	}

	@Test
	void marketPriceBeforeOpening_isNotUsedAfterTrackingStart() throws Exception {
		String suffix = UUID.randomUUID().toString().substring(0, 8);
		UUID accountId = createAccount("Val old mkt " + suffix, "OTHER", "RUB");
		UUID instrumentId = createInstrument("VOM" + suffix, "Val Old Mkt", "STOCK", "RUB");

		putSnapshot(accountId, """
				{
				  "effectiveAt": "2026-01-01T00:00:00Z",
				  "source": "MANUAL",
				  "cashBalances": [{"currency":"RUB","amount":1000}],
				  "positions": [{"instrumentId":"%s","quantity":10,"valuationUnitPrice":1000}]
				}
				""".formatted(instrumentId));

		createMarketPrice("""
				{
				  "instrumentId": "%s",
				  "priceDate": "2025-12-31",
				  "price": 900,
				  "currency": "RUB",
				  "source": "MANUAL"
				}
				""".formatted(instrumentId));

		mockMvc.perform(get("/api/portfolio/value")
						.param("accountId", accountId.toString())
						.param("date", "2026-01-02"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("MISSING_MARKET_PRICE"));
	}

	@Test
	void marketPriceOnOpeningDate_usableAfterEffectiveAt() throws Exception {
		String suffix = UUID.randomUUID().toString().substring(0, 8);
		UUID accountId = createAccount("Val open day mkt " + suffix, "OTHER", "RUB");
		UUID instrumentId = createInstrument("VODM" + suffix, "Val Open Day", "STOCK", "RUB");

		putSnapshot(accountId, """
				{
				  "effectiveAt": "2026-01-01T00:00:00Z",
				  "source": "MANUAL",
				  "cashBalances": [{"currency":"RUB","amount":1000}],
				  "positions": [{"instrumentId":"%s","quantity":10,"valuationUnitPrice":1000}]
				}
				""".formatted(instrumentId));

		createMarketPrice("""
				{
				  "instrumentId": "%s",
				  "priceDate": "2026-01-01",
				  "price": 1010,
				  "currency": "RUB",
				  "source": "MANUAL"
				}
				""".formatted(instrumentId));

		MvcResult atStart = mockMvc.perform(get("/api/portfolio/value")
						.param("accountId", accountId.toString())
						.param("date", "2026-01-01"))
				.andExpect(status().isOk())
				.andReturn();
		assertThat(new BigDecimal(
				objectMapper.readTree(atStart.getResponse().getContentAsString())
						.get("positionsMarketValue").asText()
		)).isEqualByComparingTo("10000.00");

		MvcResult later = mockMvc.perform(get("/api/portfolio/value")
						.param("accountId", accountId.toString())
						.param("date", "2026-01-02"))
				.andExpect(status().isOk())
				.andReturn();
		assertThat(new BigDecimal(
				objectMapper.readTree(later.getResponse().getContentAsString())
						.get("positionsMarketValue").asText()
		)).isEqualByComparingTo("10100.00");
	}

	@Test
	void postOpeningBuy_doesNotInheritOpeningValuationOfOtherInstrument() throws Exception {
		String suffix = UUID.randomUUID().toString().substring(0, 8);
		UUID accountId = createAccount("Val buy other " + suffix, "OTHER", "RUB");
		UUID openingInstrument = createInstrument("VOX" + suffix, "Open X", "STOCK", "RUB");
		UUID boughtInstrument = createInstrument("VOY" + suffix, "Buy Y", "STOCK", "RUB");

		putSnapshot(accountId, """
				{
				  "effectiveAt": "2026-01-01T00:00:00Z",
				  "source": "MANUAL",
				  "cashBalances": [{"currency":"RUB","amount":100000}],
				  "positions": [{"instrumentId":"%s","quantity":10,"valuationUnitPrice":1000}]
				}
				""".formatted(openingInstrument));

		createOperation("""
				{
				  "accountId": "%s",
				  "instrumentId": "%s",
				  "occurredAt": "2026-01-03T10:00:00Z",
				  "type": "BUY",
				  "quantity": 2,
				  "unitPrice": 50,
				  "amount": 100,
				  "currency": "RUB",
				  "externalId": "buy-other-%s"
				}
				""".formatted(accountId, boughtInstrument, suffix));

		createMarketPrice("""
				{
				  "instrumentId": "%s",
				  "priceDate": "2026-01-05",
				  "price": 1100,
				  "currency": "RUB",
				  "source": "MANUAL"
				}
				""".formatted(openingInstrument));
		createMarketPrice("""
				{
				  "instrumentId": "%s",
				  "priceDate": "2025-12-20",
				  "price": 40,
				  "currency": "RUB",
				  "source": "MANUAL"
				}
				""".formatted(boughtInstrument));

		MvcResult result = mockMvc.perform(get("/api/portfolio/value")
						.param("accountId", accountId.toString())
						.param("date", "2026-01-05"))
				.andExpect(status().isOk())
				.andReturn();

		JsonNode value = objectMapper.readTree(result.getResponse().getContentAsString());
		assertThat(value.get("positions")).hasSize(2);
		BigDecimal boughtMv = null;
		for (JsonNode position : value.get("positions")) {
			if (boughtInstrument.toString().equals(position.get("instrumentId").asText())) {
				boughtMv = new BigDecimal(position.get("marketValue").asText());
				assertThat(new BigDecimal(position.get("marketPrice").asText())).isEqualByComparingTo("40");
			}
		}
		assertThat(boughtMv).isNotNull();
		assertThat(boughtMv).isEqualByComparingTo("80.00");
	}

	@Test
	void historyFirstPoint_reflectsOpening_andOpeningNotExternalFlow() throws Exception {
		String suffix = UUID.randomUUID().toString().substring(0, 8);
		UUID accountId = createAccount("Val open hist " + suffix, "OTHER", "RUB");
		UUID instrumentId = createInstrument("VOE" + suffix, "Val Hist", "STOCK", "RUB");

		putSnapshot(accountId, """
				{
				  "effectiveAt": "2026-01-01T00:00:00Z",
				  "source": "MANUAL",
				  "cashBalances": [{"currency":"RUB","amount":50000}],
				  "positions": [{"instrumentId":"%s","quantity":20,"valuationUnitPrice":500}]
				}
				""".formatted(instrumentId));

		createMarketPrice("""
				{
				  "instrumentId": "%s",
				  "priceDate": "2026-01-01",
				  "price": 500,
				  "currency": "RUB",
				  "source": "MANUAL"
				}
				""".formatted(instrumentId));
		createMarketPrice("""
				{
				  "instrumentId": "%s",
				  "priceDate": "2026-01-05",
				  "price": 520,
				  "currency": "RUB",
				  "source": "MANUAL"
				}
				""".formatted(instrumentId));

		MvcResult historyResult = mockMvc.perform(get("/api/portfolio/history")
						.param("accountId", accountId.toString())
						.param("from", "2026-01-01")
						.param("to", "2026-01-05")
						.param("interval", "DAY"))
				.andExpect(status().isOk())
				.andReturn();

		JsonNode history = objectMapper.readTree(historyResult.getResponse().getContentAsString());
		JsonNode first = history.get("points").get(0);
		assertThat(first.get("date").asText()).isEqualTo("2026-01-01");
		// opening total 50000 + 20*500 = 60000
		assertThat(new BigDecimal(first.get("totalValue").asText())).isEqualByComparingTo("60000.00");
		assertThat(new BigDecimal(first.get("periodBaseline").asText())).isEqualByComparingTo("60000.00");
		assertThat(new BigDecimal(first.get("cumulativeNetExternalFlow").asText())).isEqualByComparingTo("0.00");
		assertThat(new BigDecimal(first.get("cumulativeNetExternalInvested").asText())).isEqualByComparingTo("0.00");
		assertThat(new BigDecimal(first.get("cumulativeInvestmentResult").asText())).isEqualByComparingTo("0.00");

		JsonNode last = history.get("points").get(history.get("points").size() - 1);
		assertThat(new BigDecimal(last.get("totalValue").asText())).isEqualByComparingTo("60400.00");
		assertThat(new BigDecimal(last.get("cumulativeNetExternalFlow").asText())).isEqualByComparingTo("0.00");
		assertThat(new BigDecimal(last.get("cumulativeInvestmentResult").asText())).isEqualByComparingTo("400.00");
	}

	private void putSnapshot(UUID accountId, String json) throws Exception {
		mockMvc.perform(put("/api/accounts/{id}/opening-snapshot", accountId)
						.contentType(MediaType.APPLICATION_JSON)
						.content(json))
				.andExpect(status().isOk());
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
