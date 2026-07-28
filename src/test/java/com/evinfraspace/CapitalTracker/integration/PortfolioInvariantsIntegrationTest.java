package com.evinfraspace.CapitalTracker.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.LocalDate;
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

import com.evinfraspace.CapitalTracker.marketprice.MarketPriceRepository;
import com.evinfraspace.CapitalTracker.operation.PortfolioOperationRepository;
import com.evinfraspace.CapitalTracker.support.PostgresTestcontainersConfiguration;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@SpringBootTest
@Import(PostgresTestcontainersConfiguration.class)
class PortfolioInvariantsIntegrationTest {

	@Autowired
	private WebApplicationContext webApplicationContext;

	@Autowired
	private ObjectMapper objectMapper;

	@Autowired
	private PortfolioOperationRepository operationRepository;

	@Autowired
	private MarketPriceRepository marketPriceRepository;

	private MockMvc mockMvc;

	@BeforeEach
	void setUp() {
		mockMvc = MockMvcBuilders.webAppContextSetup(webApplicationContext).build();
	}

	@Test
	void buyComputesAmountAsQuantityTimesUnitPrice() throws Exception {
		UUID accountId = createAccount("Amount compute", "OTHER", "RUB");
		UUID instrumentId = createInstrument("AMT", "Amount Corp", "STOCK", "RUB");
		createOperation("""
				{
				  "accountId": "%s",
				  "occurredAt": "2024-07-01T10:00:00Z",
				  "type": "DEPOSIT",
				  "amount": 20000,
				  "currency": "RUB"
				}
				""".formatted(accountId));

		MvcResult result = mockMvc.perform(post("/api/operations")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "accountId": "%s",
								  "instrumentId": "%s",
								  "occurredAt": "2024-07-01T11:00:00Z",
								  "type": "BUY",
								  "quantity": 10,
								  "unitPrice": 1000,
								  "currency": "RUB"
								}
								""".formatted(accountId, instrumentId)))
				.andExpect(status().isCreated())
				.andReturn();

		JsonNode body = objectMapper.readTree(result.getResponse().getContentAsString());
		assertThat(new BigDecimal(body.get("amount").asText())).isEqualByComparingTo("10000.00");
		assertThat(new BigDecimal(body.get("fee").asText())).isEqualByComparingTo("0.00");
	}

	@Test
	void buyWithInconsistentAmountIsRejected() throws Exception {
		UUID accountId = createAccount("Amount mismatch", "OTHER", "RUB");
		UUID instrumentId = createInstrument("MIS", "Mismatch Corp", "STOCK", "RUB");
		createOperation("""
				{
				  "accountId": "%s",
				  "occurredAt": "2024-07-02T10:00:00Z",
				  "type": "DEPOSIT",
				  "amount": 20000,
				  "currency": "RUB"
				}
				""".formatted(accountId));

		long before = operationRepository.count();
		mockMvc.perform(post("/api/operations")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "accountId": "%s",
								  "instrumentId": "%s",
								  "occurredAt": "2024-07-02T11:00:00Z",
								  "type": "BUY",
								  "quantity": 10,
								  "unitPrice": 1000,
								  "amount": 1,
								  "currency": "RUB"
								}
								""".formatted(accountId, instrumentId)))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INCONSISTENT_OPERATION_AMOUNT"));
		assertThat(operationRepository.count()).isEqualTo(before);
	}

	@Test
	void buyFeeIsSeparateFromTradeAmountAndReducesCash() throws Exception {
		UUID accountId = createAccount("Fee cash", "OTHER", "RUB");
		UUID instrumentId = createInstrument("FEEBUY", "Fee Buy", "STOCK", "RUB");
		createOperation("""
				{
				  "accountId": "%s",
				  "occurredAt": "2024-07-03T10:00:00Z",
				  "type": "DEPOSIT",
				  "amount": 10050,
				  "currency": "RUB"
				}
				""".formatted(accountId));

		MvcResult buy = mockMvc.perform(post("/api/operations")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "accountId": "%s",
								  "instrumentId": "%s",
								  "occurredAt": "2024-07-03T11:00:00Z",
								  "type": "BUY",
								  "quantity": 10,
								  "unitPrice": 1000,
								  "fee": 50,
								  "currency": "RUB"
								}
								""".formatted(accountId, instrumentId)))
				.andExpect(status().isCreated())
				.andReturn();
		JsonNode buyBody = objectMapper.readTree(buy.getResponse().getContentAsString());
		assertThat(new BigDecimal(buyBody.get("amount").asText())).isEqualByComparingTo("10000.00");
		assertThat(new BigDecimal(buyBody.get("fee").asText())).isEqualByComparingTo("50.00");

		createMarketPrice("""
				{
				  "instrumentId": "%s",
				  "priceDate": "2024-07-03",
				  "price": 1000,
				  "currency": "RUB",
				  "source": "MANUAL"
				}
				""".formatted(instrumentId));

		MvcResult value = mockMvc.perform(get("/api/portfolio/value")
						.param("accountId", accountId.toString())
						.param("date", "2024-07-03"))
				.andExpect(status().isOk())
				.andReturn();
		JsonNode valueBody = objectMapper.readTree(value.getResponse().getContentAsString());
		assertThat(new BigDecimal(valueBody.get("cashBalance").asText())).isEqualByComparingTo("0.00");
	}

	@Test
	void depositWithNonZeroFeeRejected() throws Exception {
		UUID accountId = createAccount("Deposit fee ban", "OTHER", "RUB");
		mockMvc.perform(post("/api/operations")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "accountId": "%s",
								  "occurredAt": "2024-07-04T10:00:00Z",
								  "type": "DEPOSIT",
								  "amount": 1000,
								  "fee": 5,
								  "currency": "RUB"
								}
								""".formatted(accountId)))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_OPERATION_FEE"));
	}

	@Test
	void feeOperationWithExtraFeeRejected() throws Exception {
		UUID accountId = createAccount("Fee fee ban", "OTHER", "RUB");
		createOperation("""
				{
				  "accountId": "%s",
				  "occurredAt": "2024-07-05T10:00:00Z",
				  "type": "DEPOSIT",
				  "amount": 1000,
				  "currency": "RUB"
				}
				""".formatted(accountId));

		mockMvc.perform(post("/api/operations")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "accountId": "%s",
								  "occurredAt": "2024-07-05T11:00:00Z",
								  "type": "FEE",
								  "amount": 10,
								  "fee": 1,
								  "currency": "RUB"
								}
								""".formatted(accountId)))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_OPERATION_FEE"));
	}

	@Test
	void cannotBuyMoreThanAvailableCash() throws Exception {
		UUID accountId = createAccount("Cash buy block", "OTHER", "RUB");
		UUID instrumentId = createInstrument("CASHBUY", "Cash Buy", "STOCK", "RUB");
		createOperation("""
				{
				  "accountId": "%s",
				  "occurredAt": "2024-07-06T10:00:00Z",
				  "type": "DEPOSIT",
				  "amount": 500,
				  "currency": "RUB"
				}
				""".formatted(accountId));

		MvcResult result = mockMvc.perform(post("/api/operations")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "accountId": "%s",
								  "instrumentId": "%s",
								  "occurredAt": "2024-07-06T11:00:00Z",
								  "type": "BUY",
								  "quantity": 1,
								  "unitPrice": 1000,
								  "currency": "RUB"
								}
								""".formatted(accountId, instrumentId)))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("INSUFFICIENT_CASH"))
				.andReturn();
		assertThat(result.getResponse().getContentAsString()).contains(accountId.toString());
	}

	@Test
	void cannotWithdrawMoreThanAvailableCash() throws Exception {
		UUID accountId = createAccount("Cash wd block", "OTHER", "RUB");
		createOperation("""
				{
				  "accountId": "%s",
				  "occurredAt": "2024-07-07T10:00:00Z",
				  "type": "DEPOSIT",
				  "amount": 100,
				  "currency": "RUB"
				}
				""".formatted(accountId));

		mockMvc.perform(post("/api/operations")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "accountId": "%s",
								  "occurredAt": "2024-07-07T11:00:00Z",
								  "type": "WITHDRAWAL",
								  "amount": 150,
								  "currency": "RUB"
								}
								""".formatted(accountId)))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("INSUFFICIENT_CASH"));
	}

	@Test
	void cannotRegisterFeeOrTaxThatMakesCashNegative() throws Exception {
		UUID accountId = createAccount("Cash fee tax", "OTHER", "RUB");
		createOperation("""
				{
				  "accountId": "%s",
				  "occurredAt": "2024-07-08T10:00:00Z",
				  "type": "DEPOSIT",
				  "amount": 10,
				  "currency": "RUB"
				}
				""".formatted(accountId));

		mockMvc.perform(post("/api/operations")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "accountId": "%s",
								  "occurredAt": "2024-07-08T11:00:00Z",
								  "type": "FEE",
								  "amount": 20,
								  "currency": "RUB"
								}
								""".formatted(accountId)))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("INSUFFICIENT_CASH"));

		mockMvc.perform(post("/api/operations")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "accountId": "%s",
								  "occurredAt": "2024-07-08T12:00:00Z",
								  "type": "TAX",
								  "amount": 15,
								  "currency": "RUB"
								}
								""".formatted(accountId)))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("INSUFFICIENT_CASH"));
	}

	@Test
	void affordableOperationPersistsSuccessfully() throws Exception {
		UUID accountId = createAccount("Cash ok", "OTHER", "RUB");
		createOperation("""
				{
				  "accountId": "%s",
				  "occurredAt": "2024-07-09T10:00:00Z",
				  "type": "DEPOSIT",
				  "amount": 1000,
				  "currency": "RUB"
				}
				""".formatted(accountId));
		createOperation("""
				{
				  "accountId": "%s",
				  "occurredAt": "2024-07-09T11:00:00Z",
				  "type": "WITHDRAWAL",
				  "amount": 400,
				  "currency": "RUB"
				}
				""".formatted(accountId));
	}

	@Test
	void backdatedSellBreakingFuturePositionIsRejectedWithoutPersist() throws Exception {
		UUID accountId = createAccount("Timeline pos", "OTHER", "RUB");
		UUID instrumentId = createInstrument("TLPOS", "Timeline Pos", "STOCK", "RUB");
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
				  "occurredAt": "2024-01-10T10:00:00Z",
				  "type": "BUY",
				  "quantity": 10,
				  "unitPrice": 100,
				  "currency": "RUB"
				}
				""".formatted(accountId, instrumentId));
		createOperation("""
				{
				  "accountId": "%s",
				  "instrumentId": "%s",
				  "occurredAt": "2024-01-20T10:00:00Z",
				  "type": "SELL",
				  "quantity": 10,
				  "unitPrice": 100,
				  "currency": "RUB"
				}
				""".formatted(accountId, instrumentId));

		long before = operationRepository.count();
		mockMvc.perform(post("/api/operations")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "accountId": "%s",
								  "instrumentId": "%s",
								  "occurredAt": "2024-01-15T10:00:00Z",
								  "type": "SELL",
								  "quantity": 5,
								  "unitPrice": 100,
								  "currency": "RUB"
								}
								""".formatted(accountId, instrumentId)))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("PORTFOLIO_TIMELINE_VIOLATION"));
		assertThat(operationRepository.count()).isEqualTo(before);
	}

	@Test
	void backdatedWithdrawalBreakingFutureCashIsRejectedWithoutPersist() throws Exception {
		UUID accountId = createAccount("Timeline cash", "OTHER", "RUB");
		createOperation("""
				{
				  "accountId": "%s",
				  "occurredAt": "2024-02-01T10:00:00Z",
				  "type": "DEPOSIT",
				  "amount": 1000,
				  "currency": "RUB"
				}
				""".formatted(accountId));
		createOperation("""
				{
				  "accountId": "%s",
				  "occurredAt": "2024-02-20T10:00:00Z",
				  "type": "WITHDRAWAL",
				  "amount": 800,
				  "currency": "RUB"
				}
				""".formatted(accountId));

		long before = operationRepository.count();
		mockMvc.perform(post("/api/operations")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "accountId": "%s",
								  "occurredAt": "2024-02-10T10:00:00Z",
								  "type": "WITHDRAWAL",
								  "amount": 300,
								  "currency": "RUB"
								}
								""".formatted(accountId)))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("PORTFOLIO_TIMELINE_VIOLATION"));
		assertThat(operationRepository.count()).isEqualTo(before);
	}

	@Test
	void validBackdatedOperationPersists() throws Exception {
		UUID accountId = createAccount("Timeline ok", "OTHER", "RUB");
		UUID instrumentId = createInstrument("TLOK", "Timeline Ok", "STOCK", "RUB");
		createOperation("""
				{
				  "accountId": "%s",
				  "occurredAt": "2024-03-01T10:00:00Z",
				  "type": "DEPOSIT",
				  "amount": 10000,
				  "currency": "RUB"
				}
				""".formatted(accountId));
		createOperation("""
				{
				  "accountId": "%s",
				  "instrumentId": "%s",
				  "occurredAt": "2024-03-10T10:00:00Z",
				  "type": "BUY",
				  "quantity": 10,
				  "unitPrice": 100,
				  "currency": "RUB"
				}
				""".formatted(accountId, instrumentId));
		createOperation("""
				{
				  "accountId": "%s",
				  "instrumentId": "%s",
				  "occurredAt": "2024-03-20T10:00:00Z",
				  "type": "SELL",
				  "quantity": 4,
				  "unitPrice": 100,
				  "currency": "RUB"
				}
				""".formatted(accountId, instrumentId));

		createOperation("""
				{
				  "accountId": "%s",
				  "instrumentId": "%s",
				  "occurredAt": "2024-03-15T10:00:00Z",
				  "type": "SELL",
				  "quantity": 3,
				  "unitPrice": 100,
				  "currency": "RUB"
				}
				""".formatted(accountId, instrumentId));
	}

	@Test
	void cannotCreateTwoMarketPricesForSameInstrumentAndDate() throws Exception {
		UUID instrumentId = createInstrument("PRDUP", "Price Dup", "STOCK", "RUB");
		createMarketPrice("""
				{
				  "instrumentId": "%s",
				  "priceDate": "2024-08-01",
				  "price": 100,
				  "currency": "RUB",
				  "source": "MANUAL"
				}
				""".formatted(instrumentId));

		mockMvc.perform(post("/api/market-prices")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "instrumentId": "%s",
								  "priceDate": "2024-08-01",
								  "price": 110,
								  "currency": "RUB",
								  "source": "BROKER"
								}
								""".formatted(instrumentId)))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("MARKET_PRICE_EXISTS"));
	}

	@Test
	void valuationUsesLatestPriceOnOrBeforeDate() throws Exception {
		UUID accountId = createAccount("Price asof", "OTHER", "RUB");
		UUID instrumentId = createInstrument("PRASOF", "Price Asof", "STOCK", "RUB");
		createOperation("""
				{
				  "accountId": "%s",
				  "occurredAt": "2024-08-01T10:00:00Z",
				  "type": "DEPOSIT",
				  "amount": 10000,
				  "currency": "RUB"
				}
				""".formatted(accountId));
		createOperation("""
				{
				  "accountId": "%s",
				  "instrumentId": "%s",
				  "occurredAt": "2024-08-01T11:00:00Z",
				  "type": "BUY",
				  "quantity": 1,
				  "unitPrice": 100,
				  "currency": "RUB"
				}
				""".formatted(accountId, instrumentId));
		createMarketPrice("""
				{
				  "instrumentId": "%s",
				  "priceDate": "2024-08-01",
				  "price": 100,
				  "currency": "RUB",
				  "source": "MANUAL"
				}
				""".formatted(instrumentId));
		createMarketPrice("""
				{
				  "instrumentId": "%s",
				  "priceDate": "2024-08-10",
				  "price": 150,
				  "currency": "RUB",
				  "source": "MANUAL"
				}
				""".formatted(instrumentId));

		MvcResult onFifth = mockMvc.perform(get("/api/portfolio/value")
						.param("accountId", accountId.toString())
						.param("date", "2024-08-05"))
				.andExpect(status().isOk())
				.andReturn();
		JsonNode fifth = objectMapper.readTree(onFifth.getResponse().getContentAsString());
		assertThat(new BigDecimal(fifth.get("positionsMarketValue").asText())).isEqualByComparingTo("100.00");

		MvcResult onTenth = mockMvc.perform(get("/api/portfolio/value")
						.param("accountId", accountId.toString())
						.param("date", "2024-08-10"))
				.andExpect(status().isOk())
				.andReturn();
		JsonNode tenth = objectMapper.readTree(onTenth.getResponse().getContentAsString());
		assertThat(new BigDecimal(tenth.get("positionsMarketValue").asText())).isEqualByComparingTo("150.00");
	}

	@Test
	void marketPriceRepositoryReturnsSingleLatestRow() throws Exception {
		UUID instrumentId = createInstrument("PRONE", "Price One", "STOCK", "RUB");
		createMarketPrice("""
				{
				  "instrumentId": "%s",
				  "priceDate": "2024-09-01",
				  "price": 10,
				  "currency": "RUB",
				  "source": "MANUAL"
				}
				""".formatted(instrumentId));
		createMarketPrice("""
				{
				  "instrumentId": "%s",
				  "priceDate": "2024-09-05",
				  "price": 20,
				  "currency": "RUB",
				  "source": "MANUAL"
				}
				""".formatted(instrumentId));
		createMarketPrice("""
				{
				  "instrumentId": "%s",
				  "priceDate": "2024-09-10",
				  "price": 30,
				  "currency": "RUB",
				  "source": "MANUAL"
				}
				""".formatted(instrumentId));

		var latest = marketPriceRepository.findLatestOnOrBefore(instrumentId, LocalDate.of(2024, 9, 7));
		assertThat(latest).isPresent();
		assertThat(latest.get().getPriceDate()).isEqualTo(LocalDate.of(2024, 9, 5));
		assertThat(latest.get().getPrice()).isEqualByComparingTo("20");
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
