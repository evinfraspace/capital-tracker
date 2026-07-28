package com.evinfraspace.CapitalTracker.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.util.UUID;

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

import org.junit.jupiter.api.BeforeEach;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@SpringBootTest
@Import(PostgresTestcontainersConfiguration.class)
class PortfolioMvpIntegrationTest {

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
	void mandatoryMvpScenario_depositBuyPriceMove() throws Exception {
		UUID accountId = createAccount("MVP RUB", "T_INVESTMENTS", "RUB");
		createOperation("""
				{
				  "accountId": "%s",
				  "occurredAt": "2024-01-10T10:00:00Z",
				  "type": "DEPOSIT",
				  "amount": 100000,
				  "fee": 0,
				  "currency": "RUB",
				  "externalId": "dep-1"
				}
				""".formatted(accountId));

		UUID instrumentId = createInstrument("TEST", "Test Fund", "FUND", "RUB");

		createOperation("""
				{
				  "accountId": "%s",
				  "instrumentId": "%s",
				  "occurredAt": "2024-01-10T12:00:00Z",
				  "type": "BUY",
				  "quantity": 10,
				  "unitPrice": 1000,
				  "amount": 10000,
				  "fee": 0,
				  "currency": "RUB",
				  "externalId": "buy-1"
				}
				""".formatted(accountId, instrumentId));

		createMarketPrice("""
				{
				  "instrumentId": "%s",
				  "priceDate": "2024-01-15",
				  "price": 1100,
				  "currency": "RUB",
				  "source": "MANUAL"
				}
				""".formatted(instrumentId));

		MvcResult valueResult = mockMvc.perform(get("/api/portfolio/value")
						.param("accountId", accountId.toString())
						.param("date", "2024-01-15"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.cashBalance").value(90000.0))
				.andExpect(jsonPath("$.positionsMarketValue").value(11000.0))
				.andExpect(jsonPath("$.totalValue").value(101000.0))
				.andReturn();

		JsonNode value = objectMapper.readTree(valueResult.getResponse().getContentAsString());
		assertThat(new BigDecimal(value.get("cashBalance").asText())).isEqualByComparingTo("90000.00");
		assertThat(new BigDecimal(value.get("positionsMarketValue").asText())).isEqualByComparingTo("11000.00");
		assertThat(new BigDecimal(value.get("totalValue").asText())).isEqualByComparingTo("101000.00");

		MvcResult changeResult = mockMvc.perform(get("/api/portfolio/change")
						.param("accountId", accountId.toString())
						.param("from", "2024-01-01")
						.param("to", "2024-01-15"))
				.andExpect(status().isOk())
				.andReturn();

		JsonNode change = objectMapper.readTree(changeResult.getResponse().getContentAsString());
		assertThat(new BigDecimal(change.get("deposits").asText())).isEqualByComparingTo("100000.00");
		assertThat(new BigDecimal(change.get("withdrawals").asText())).isEqualByComparingTo("0.00");
		assertThat(new BigDecimal(change.get("investmentResult").asText())).isEqualByComparingTo("1000.00");
		assertThat(new BigDecimal(change.get("residualMarketAndTradingResult").asText()))
				.isEqualByComparingTo("1000.00");
	}

	@Test
	void secondScenario_feeDividendAndWithdrawal() throws Exception {
		UUID accountId = createAccount("Income account", "SBER_INVESTMENTS", "RUB");
		UUID instrumentId = createInstrument("SBER", "Sberbank", "STOCK", "RUB");

		createOperation("""
				{
				  "accountId": "%s",
				  "occurredAt": "2024-03-01T09:00:00Z",
				  "type": "DEPOSIT",
				  "amount": 50000,
				  "currency": "RUB",
				  "externalId": "dep-2"
				}
				""".formatted(accountId));

		createOperation("""
				{
				  "accountId": "%s",
				  "instrumentId": "%s",
				  "occurredAt": "2024-03-01T11:00:00Z",
				  "type": "BUY",
				  "quantity": 100,
				  "unitPrice": 250,
				  "amount": 25000,
				  "fee": 50,
				  "currency": "RUB",
				  "externalId": "buy-2"
				}
				""".formatted(accountId, instrumentId));

		createOperation("""
				{
				  "accountId": "%s",
				  "instrumentId": "%s",
				  "occurredAt": "2024-03-10T10:00:00Z",
				  "type": "DIVIDEND",
				  "amount": 800,
				  "fee": 0,
				  "currency": "RUB",
				  "externalId": "div-1"
				}
				""".formatted(accountId, instrumentId));

		createOperation("""
				{
				  "accountId": "%s",
				  "occurredAt": "2024-03-12T10:00:00Z",
				  "type": "WITHDRAWAL",
				  "amount": 5000,
				  "currency": "RUB",
				  "externalId": "wd-1"
				}
				""".formatted(accountId));

		createMarketPrice("""
				{
				  "instrumentId": "%s",
				  "priceDate": "2024-03-15",
				  "price": 260,
				  "currency": "RUB",
				  "source": "MANUAL"
				}
				""".formatted(instrumentId));

		// cash: 50000 - 25000 - 50 + 800 - 5000 = 20750
		// positions: 100 * 260 = 26000
		// total: 46750
		MvcResult valueResult = mockMvc.perform(get("/api/portfolio/value")
						.param("accountId", accountId.toString())
						.param("date", "2024-03-15"))
				.andExpect(status().isOk())
				.andReturn();
		JsonNode value = objectMapper.readTree(valueResult.getResponse().getContentAsString());
		assertThat(new BigDecimal(value.get("cashBalance").asText())).isEqualByComparingTo("20750.00");
		assertThat(new BigDecimal(value.get("positionsMarketValue").asText())).isEqualByComparingTo("26000.00");
		assertThat(new BigDecimal(value.get("totalValue").asText())).isEqualByComparingTo("46750.00");

		MvcResult changeResult = mockMvc.perform(get("/api/portfolio/change")
						.param("accountId", accountId.toString())
						.param("from", "2024-02-28")
						.param("to", "2024-03-15"))
				.andExpect(status().isOk())
				.andReturn();
		JsonNode change = objectMapper.readTree(changeResult.getResponse().getContentAsString());
		assertThat(new BigDecimal(change.get("deposits").asText())).isEqualByComparingTo("50000.00");
		assertThat(new BigDecimal(change.get("withdrawals").asText())).isEqualByComparingTo("5000.00");
		assertThat(new BigDecimal(change.get("dividends").asText())).isEqualByComparingTo("800.00");
		assertThat(new BigDecimal(change.get("fees").asText())).isEqualByComparingTo("50.00");
		// investmentResult = 46750 - 0 - 50000 + 5000 = 1750
		assertThat(new BigDecimal(change.get("investmentResult").asText())).isEqualByComparingTo("1750.00");
		// residual = 1750 - 800 + 50 = 1000 (market +1000 on shares: 100*(260-250))
		assertThat(new BigDecimal(change.get("residualMarketAndTradingResult").asText()))
				.isEqualByComparingTo("1000.00");
	}

	@Test
	void validationAndNotFoundAndConflictAreUniform() throws Exception {
		mockMvc.perform(post("/api/accounts")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"name":"","broker":"OTHER","baseCurrency":"RUB"}
								"""))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
				.andExpect(jsonPath("$.path").value("/api/accounts"))
				.andExpect(jsonPath("$.fieldErrors").isArray());

		mockMvc.perform(get("/api/accounts/{id}", UUID.randomUUID()))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("NOT_FOUND"));

		UUID accountId = createAccount("Conflict account", "OTHER", "RUB");
		createOperation("""
				{
				  "accountId": "%s",
				  "occurredAt": "2024-04-01T10:00:00Z",
				  "type": "DEPOSIT",
				  "amount": 1000,
				  "currency": "RUB",
				  "externalId": "same-ext"
				}
				""".formatted(accountId));

		mockMvc.perform(post("/api/operations")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "accountId": "%s",
								  "occurredAt": "2024-04-01T11:00:00Z",
								  "type": "DEPOSIT",
								  "amount": 2000,
								  "currency": "RUB",
								  "externalId": "same-ext"
								}
								""".formatted(accountId)))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("OPERATION_EXTERNAL_ID_EXISTS"));
	}

	@Test
	void missingMarketPriceReturnsDomainError() throws Exception {
		UUID accountId = createAccount("No price", "OTHER", "RUB");
		UUID instrumentId = createInstrument("NOPRICE", "No Price Fund", "FUND", "RUB");
		createOperation("""
				{
				  "accountId": "%s",
				  "occurredAt": "2024-05-01T10:00:00Z",
				  "type": "DEPOSIT",
				  "amount": 10000,
				  "currency": "RUB"
				}
				""".formatted(accountId));
		createOperation("""
				{
				  "accountId": "%s",
				  "instrumentId": "%s",
				  "occurredAt": "2024-05-01T11:00:00Z",
				  "type": "BUY",
				  "quantity": 1,
				  "unitPrice": 1000,
				  "amount": 1000,
				  "currency": "RUB"
				}
				""".formatted(accountId, instrumentId));

		mockMvc.perform(get("/api/portfolio/value")
						.param("accountId", accountId.toString())
						.param("date", "2024-05-01"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("MISSING_MARKET_PRICE"));
	}

	@Test
	void cannotSellMoreThanHeld() throws Exception {
		UUID accountId = createAccount("Short sell blocked", "OTHER", "RUB");
		UUID instrumentId = createInstrument("HOLD", "Hold Corp", "STOCK", "RUB");
		createOperation("""
				{
				  "accountId": "%s",
				  "occurredAt": "2024-06-01T10:00:00Z",
				  "type": "DEPOSIT",
				  "amount": 10000,
				  "currency": "RUB"
				}
				""".formatted(accountId));
		createOperation("""
				{
				  "accountId": "%s",
				  "instrumentId": "%s",
				  "occurredAt": "2024-06-01T11:00:00Z",
				  "type": "BUY",
				  "quantity": 2,
				  "unitPrice": 100,
				  "amount": 200,
				  "currency": "RUB"
				}
				""".formatted(accountId, instrumentId));

		mockMvc.perform(post("/api/operations")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "accountId": "%s",
								  "instrumentId": "%s",
								  "occurredAt": "2024-06-02T11:00:00Z",
								  "type": "SELL",
								  "quantity": 5,
								  "unitPrice": 100,
								  "amount": 500,
								  "currency": "RUB"
								}
								""".formatted(accountId, instrumentId)))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("INSUFFICIENT_POSITION"));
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
