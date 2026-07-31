package com.evinfraspace.CapitalTracker.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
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

import com.evinfraspace.CapitalTracker.operation.PortfolioOperation;
import com.evinfraspace.CapitalTracker.operation.PortfolioOperationRepository;
import com.evinfraspace.CapitalTracker.operationimport.OperationImportItem;
import com.evinfraspace.CapitalTracker.operationimport.OperationImportItemRepository;
import com.evinfraspace.CapitalTracker.support.PostgresTestcontainersConfiguration;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@SpringBootTest
@Import(PostgresTestcontainersConfiguration.class)
class MulticurrencySettlementIntegrationTest {

	@Autowired
	private WebApplicationContext webApplicationContext;

	@Autowired
	private ObjectMapper objectMapper;

	@Autowired
	private PortfolioOperationRepository operationRepository;

	@Autowired
	private OperationImportItemRepository importItemRepository;

	private MockMvc mockMvc;

	@BeforeEach
	void setUp() {
		mockMvc = MockMvcBuilders.webAppContextSetup(webApplicationContext).build();
	}

	@Test
	void manualSellOfzUsesSettlementWithAccruedInterest() throws Exception {
		UUID accountId = createAccount("OFZ settle", "OTHER", "RUB");
		UUID ofzId = createInstrument("OFZ26238", "OFZ 26238", "BOND", "RUB");

		createOperation("""
				{
				  "accountId": "%s",
				  "occurredAt": "2024-07-01T09:00:00Z",
				  "type": "DEPOSIT",
				  "amount": 100000,
				  "currency": "RUB"
				}
				""".formatted(accountId));
		createOperation("""
				{
				  "accountId": "%s",
				  "instrumentId": "%s",
				  "occurredAt": "2024-07-01T10:00:00Z",
				  "type": "BUY",
				  "quantity": 44,
				  "unitPrice": 970.99,
				  "accruedInterest": 1247.84,
				  "settlementAmount": 43971.40,
				  "fee": 0,
				  "currency": "RUB"
				}
				""".formatted(accountId, ofzId));

		MvcResult sell = mockMvc.perform(post("/api/operations")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "accountId": "%s",
								  "instrumentId": "%s",
								  "occurredAt": "2024-07-10T10:00:00Z",
								  "type": "SELL",
								  "quantity": 44,
								  "unitPrice": 970.99,
								  "accruedInterest": 1247.84,
								  "settlementAmount": 43971.40,
								  "fee": 0,
								  "currency": "RUB"
								}
								""".formatted(accountId, ofzId)))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.amount").value(42723.56))
				.andExpect(jsonPath("$.accruedInterest").value(1247.84))
				.andExpect(jsonPath("$.settlementAmount").value(43971.40))
				.andReturn();

		JsonNode body = objectMapper.readTree(sell.getResponse().getContentAsString());
		assertThat(new BigDecimal(body.get("settlementAmount").asText())).isEqualByComparingTo("43971.40");

		mockMvc.perform(get("/api/portfolio/value")
						.param("accountId", accountId.toString())
						.param("date", "2024-07-10"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.valuationStatus").value("COMPLETE"))
				.andExpect(jsonPath("$.cashBalance").value(100000.0))
				.andExpect(jsonPath("$.totalValue").value(100000.0));
	}

	@Test
	void multicurrencyDepositAndCoupon_valueFxRequired_changeHistoryConflict() throws Exception {
		UUID accountId = createAccount("Multi FX", "OTHER", "RUB");
		UUID cnyBond = createInstrument("CNYB", "CNY Bond", "BOND", "CNY");

		createOperation("""
				{
				  "accountId": "%s",
				  "occurredAt": "2024-08-01T09:00:00Z",
				  "type": "DEPOSIT",
				  "amount": 50000,
				  "currency": "RUB"
				}
				""".formatted(accountId));
		createOperation("""
				{
				  "accountId": "%s",
				  "occurredAt": "2024-08-01T10:00:00Z",
				  "type": "DEPOSIT",
				  "amount": 1000,
				  "currency": "CNY"
				}
				""".formatted(accountId));
		createOperation("""
				{
				  "accountId": "%s",
				  "instrumentId": "%s",
				  "occurredAt": "2024-08-05T10:00:00Z",
				  "type": "COUPON",
				  "amount": 25,
				  "fee": 0,
				  "currency": "CNY"
				}
				""".formatted(accountId, cnyBond));

		mockMvc.perform(get("/api/portfolio/value")
						.param("accountId", accountId.toString())
						.param("date", "2024-08-10"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.valuationStatus").value("FX_REQUIRED"))
				.andExpect(jsonPath("$.totalValue").value(org.hamcrest.Matchers.nullValue()))
				.andExpect(jsonPath("$.unconvertedCurrencies[0]").value("CNY"))
				.andExpect(jsonPath("$.currencyBuckets").isArray());

		mockMvc.perform(get("/api/portfolio/change")
						.param("accountId", accountId.toString())
						.param("from", "2024-08-01")
						.param("to", "2024-08-10"))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("FX_CONVERSION_REQUIRED"))
				.andExpect(jsonPath("$.currencies[0]").value("CNY"));

		mockMvc.perform(get("/api/portfolio/history")
						.param("accountId", accountId.toString())
						.param("from", "2024-08-01")
						.param("to", "2024-08-10")
						.param("interval", "DAY"))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("FX_CONVERSION_REQUIRED"))
				.andExpect(jsonPath("$.currencies[0]").value("CNY"));
	}

	@Test
	void cnyDepositAndWithdrawalWithZeroNetBalance_changeRequiresFx() throws Exception {
		UUID accountId = createAccount("CNY net zero change", "OTHER", "RUB");

		createOperation("""
				{
				  "accountId": "%s",
				  "occurredAt": "2024-10-01T09:00:00Z",
				  "type": "DEPOSIT",
				  "amount": 50000,
				  "currency": "RUB"
				}
				""".formatted(accountId));
		createOperation("""
				{
				  "accountId": "%s",
				  "occurredAt": "2024-10-02T10:00:00Z",
				  "type": "DEPOSIT",
				  "amount": 100,
				  "currency": "CNY"
				}
				""".formatted(accountId));
		createOperation("""
				{
				  "accountId": "%s",
				  "occurredAt": "2024-10-02T15:00:00Z",
				  "type": "WITHDRAWAL",
				  "amount": 100,
				  "currency": "CNY"
				}
				""".formatted(accountId));

		mockMvc.perform(get("/api/portfolio/value")
						.param("accountId", accountId.toString())
						.param("date", "2024-10-01"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.valuationStatus").value("COMPLETE"));
		mockMvc.perform(get("/api/portfolio/value")
						.param("accountId", accountId.toString())
						.param("date", "2024-10-03"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.valuationStatus").value("COMPLETE"));

		mockMvc.perform(get("/api/portfolio/change")
						.param("accountId", accountId.toString())
						.param("from", "2024-10-01")
						.param("to", "2024-10-03"))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("FX_CONVERSION_REQUIRED"))
				.andExpect(jsonPath("$.currencies[0]").value("CNY"));
	}

	@Test
	void cnyCouponAndFeeWithZeroNetBalance_changeRequiresFx() throws Exception {
		UUID accountId = createAccount("CNY coupon fee", "OTHER", "RUB");
		UUID cnyBond = createInstrument("CNYCF", "CNY Coupon Fee Bond", "BOND", "CNY");

		createOperation("""
				{
				  "accountId": "%s",
				  "occurredAt": "2024-10-01T09:00:00Z",
				  "type": "DEPOSIT",
				  "amount": 10000,
				  "currency": "RUB"
				}
				""".formatted(accountId));
		createOperation("""
				{
				  "accountId": "%s",
				  "instrumentId": "%s",
				  "occurredAt": "2024-10-05T10:00:00Z",
				  "type": "COUPON",
				  "amount": 75.80,
				  "fee": 0,
				  "currency": "CNY"
				}
				""".formatted(accountId, cnyBond));
		createOperation("""
				{
				  "accountId": "%s",
				  "occurredAt": "2024-10-05T11:00:00Z",
				  "type": "FEE",
				  "amount": 75.80,
				  "currency": "CNY"
				}
				""".formatted(accountId));

		mockMvc.perform(get("/api/portfolio/value")
						.param("accountId", accountId.toString())
						.param("date", "2024-10-06"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.valuationStatus").value("COMPLETE"));

		mockMvc.perform(get("/api/portfolio/change")
						.param("accountId", accountId.toString())
						.param("from", "2024-10-01")
						.param("to", "2024-10-06"))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("FX_CONVERSION_REQUIRED"))
				.andExpect(jsonPath("$.currencies").value(org.hamcrest.Matchers.contains("CNY")));
	}

	@Test
	void cnyOpsInsideDay_historyRequiresFxEvenIfNetZero() throws Exception {
		UUID accountId = createAccount("CNY history day", "OTHER", "RUB");

		createOperation("""
				{
				  "accountId": "%s",
				  "occurredAt": "2024-11-01T09:00:00Z",
				  "type": "DEPOSIT",
				  "amount": 10000,
				  "currency": "RUB"
				}
				""".formatted(accountId));
		createOperation("""
				{
				  "accountId": "%s",
				  "occurredAt": "2024-11-02T10:00:00Z",
				  "type": "DEPOSIT",
				  "amount": 50,
				  "currency": "CNY"
				}
				""".formatted(accountId));
		createOperation("""
				{
				  "accountId": "%s",
				  "occurredAt": "2024-11-02T18:00:00Z",
				  "type": "WITHDRAWAL",
				  "amount": 50,
				  "currency": "CNY"
				}
				""".formatted(accountId));

		mockMvc.perform(get("/api/portfolio/history")
						.param("accountId", accountId.toString())
						.param("from", "2024-11-01")
						.param("to", "2024-11-03")
						.param("interval", "DAY"))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("FX_CONVERSION_REQUIRED"))
				.andExpect(jsonPath("$.currencies[0]").value("CNY"));
	}

	@Test
	void rubOnlyChangeAndHistoryRemainComplete() throws Exception {
		UUID accountId = createAccount("RUB only aggregates", "OTHER", "RUB");

		createOperation("""
				{
				  "accountId": "%s",
				  "occurredAt": "2024-12-01T09:00:00Z",
				  "type": "DEPOSIT",
				  "amount": 100000,
				  "currency": "RUB"
				}
				""".formatted(accountId));
		createOperation("""
				{
				  "accountId": "%s",
				  "occurredAt": "2024-12-02T09:00:00Z",
				  "type": "WITHDRAWAL",
				  "amount": 1000,
				  "currency": "RUB"
				}
				""".formatted(accountId));

		mockMvc.perform(get("/api/portfolio/change")
						.param("accountId", accountId.toString())
						.param("from", "2024-12-01")
						.param("to", "2024-12-03"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.deposits").value(0.0))
				.andExpect(jsonPath("$.withdrawals").value(1000.0));

		mockMvc.perform(get("/api/portfolio/history")
						.param("accountId", accountId.toString())
						.param("from", "2024-12-01")
						.param("to", "2024-12-03")
						.param("interval", "DAY"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.points").isArray());
	}

	@Test
	void manualBuyNormalizesQuantityPriceBeforeAmount() throws Exception {
		UUID accountId = createAccount("Normalize BUY", "OTHER", "RUB");
		UUID instrumentId = createInstrument("NRM", "Normalize Stock", "STOCK", "RUB");

		createOperation("""
				{
				  "accountId": "%s",
				  "occurredAt": "2025-01-01T09:00:00Z",
				  "type": "DEPOSIT",
				  "amount": 100000,
				  "currency": "RUB"
				}
				""".formatted(accountId));

		MvcResult created = mockMvc.perform(post("/api/operations")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "accountId": "%s",
								  "instrumentId": "%s",
								  "occurredAt": "2025-01-02T10:00:00Z",
								  "type": "BUY",
								  "quantity": 44.000000004,
								  "unitPrice": 970.990000004,
								  "accruedInterest": 1247.84,
								  "fee": 128.170000001,
								  "currency": "RUB"
								}
								""".formatted(accountId, instrumentId)))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.amount").value(42723.56))
				.andExpect(jsonPath("$.settlementAmount").value(43971.40))
				.andExpect(jsonPath("$.fee").value(128.17))
				.andReturn();

		JsonNode body = objectMapper.readTree(created.getResponse().getContentAsString());
		BigDecimal quantity = new BigDecimal(body.get("quantity").asText());
		BigDecimal unitPrice = new BigDecimal(body.get("unitPrice").asText());
		BigDecimal amount = new BigDecimal(body.get("amount").asText());
		assertThat(amount).isEqualByComparingTo(
				com.evinfraspace.CapitalTracker.common.MoneyMath.multiplyMoney(quantity, unitPrice)
		);

		mockMvc.perform(post("/api/market-prices")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "instrumentId": "%s",
								  "priceDate": "2025-01-02",
								  "price": 970.99,
								  "currency": "RUB",
								  "source": "MANUAL"
								}
								""".formatted(instrumentId)))
				.andExpect(status().isCreated());

		mockMvc.perform(get("/api/portfolio/value")
						.param("accountId", accountId.toString())
						.param("date", "2025-01-02"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.positions[0].currency").value("RUB"));
	}

	@Test
	void importPreviewAndConfirmShareNormalizedAmount() throws Exception {
		UUID accountId = createAccount("Import normalize", "OTHER", "RUB");
		UUID instrumentId = createInstrument("IMPNRM", "Import Normalize", "STOCK", "RUB");

		MvcResult preview = mockMvc.perform(post("/api/operation-imports/preview")
						.contentType(MediaType.APPLICATION_JSON)
						.content(previewJson(accountId, """
								[
								  {
								    "sourceOperationId": "nrm-dep",
								    "sourceOrder": 1,
								    "occurredAt": "2025-02-01T09:00:00Z",
								    "type": "DEPOSIT",
								    "amount": 100000,
								    "currency": "RUB"
								  },
								  {
								    "sourceOperationId": "nrm-buy",
								    "sourceOrder": 2,
								    "occurredAt": "2025-02-02T09:00:00Z",
								    "type": "BUY",
								    "instrumentId": "%s",
								    "quantity": 10.000000004,
								    "unitPrice": 100.000000004,
								    "fee": 0,
								    "currency": "RUB"
								  }
								]
								""".formatted(instrumentId))))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.confirmable").value(true))
				.andExpect(jsonPath("$.items[1].amount").value(1000.0))
				.andReturn();

		JsonNode previewBody = objectMapper.readTree(preview.getResponse().getContentAsString());
		UUID batchId = UUID.fromString(previewBody.get("id").asText());
		BigDecimal previewAmount = new BigDecimal(previewBody.get("items").get(1).get("amount").asText());

		mockMvc.perform(post("/api/operation-imports/{batchId}/confirm", batchId))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("CONFIRMED"));

		PortfolioOperation buy = operationRepository.findAllByAccountIdOrdered(accountId).stream()
				.filter(op -> "nrm-buy".equals(op.getExternalId()))
				.findFirst()
				.orElseThrow();
		assertThat(buy.getAmount()).isEqualByComparingTo(previewAmount);
		assertThat(buy.getAmount()).isEqualByComparingTo(
				com.evinfraspace.CapitalTracker.common.MoneyMath.multiplyMoney(buy.getQuantity(), buy.getUnitPrice())
		);
	}

	@Test
	void sellWithAccruedShowsSettlementFieldsInApi() throws Exception {
		UUID accountId = createAccount("Sell UI fields", "OTHER", "RUB");
		UUID ofzId = createInstrument("OFZUI", "OFZ UI", "BOND", "RUB");

		createOperation("""
				{
				  "accountId": "%s",
				  "occurredAt": "2025-03-01T09:00:00Z",
				  "type": "DEPOSIT",
				  "amount": 100000,
				  "currency": "RUB"
				}
				""".formatted(accountId));
		createOperation("""
				{
				  "accountId": "%s",
				  "instrumentId": "%s",
				  "occurredAt": "2025-03-01T10:00:00Z",
				  "type": "BUY",
				  "quantity": 44,
				  "unitPrice": 970.99,
				  "accruedInterest": 1247.84,
				  "fee": 0,
				  "currency": "RUB"
				}
				""".formatted(accountId, ofzId));

		mockMvc.perform(post("/api/operations")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "accountId": "%s",
								  "instrumentId": "%s",
								  "occurredAt": "2025-03-10T10:00:00Z",
								  "type": "SELL",
								  "quantity": 44,
								  "unitPrice": 970.99,
								  "accruedInterest": 1247.84,
								  "fee": 128.17,
								  "currency": "RUB"
								}
								""".formatted(accountId, ofzId)))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.amount").value(42723.56))
				.andExpect(jsonPath("$.accruedInterest").value(1247.84))
				.andExpect(jsonPath("$.settlementAmount").value(43971.40))
				.andExpect(jsonPath("$.fee").value(128.17));
	}

	@Test
	void importLegacyJsonWithoutSettlementFieldsStillWorks() throws Exception {
		UUID accountId = createAccount("Legacy import", "OTHER", "RUB");
		UUID instrumentId = createInstrument("LEG", "Legacy Stock", "STOCK", "RUB");

		MvcResult preview = mockMvc.perform(post("/api/operation-imports/preview")
						.contentType(MediaType.APPLICATION_JSON)
						.content(previewJson(accountId, """
								[
								  {
								    "sourceOperationId": "leg-dep",
								    "sourceOrder": 1,
								    "occurredAt": "2026-02-01T09:00:00Z",
								    "type": "DEPOSIT",
								    "amount": 100000,
								    "currency": "RUB"
								  },
								  {
								    "sourceOperationId": "leg-buy",
								    "sourceOrder": 2,
								    "occurredAt": "2026-02-02T09:00:00Z",
								    "type": "BUY",
								    "instrumentId": "%s",
								    "quantity": 10,
								    "unitPrice": 1000,
								    "fee": 0,
								    "currency": "RUB"
								  }
								]
								""".formatted(instrumentId))))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.confirmable").value(true))
				.andExpect(jsonPath("$.items[1].settlementAmount").value(10000.0))
				.andReturn();

		UUID batchId = UUID.fromString(objectMapper.readTree(preview.getResponse().getContentAsString()).get("id").asText());
		mockMvc.perform(post("/api/operation-imports/{id}/confirm", batchId))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("CONFIRMED"));

		List<PortfolioOperation> ops = operationRepository.findAllByAccountIdOrdered(accountId);
		assertThat(ops).hasSize(2);
		assertThat(ops.get(1).getSettlementAmount()).isEqualByComparingTo("10000");
		assertThat(ops.get(1).getAccruedInterest()).isEqualByComparingTo("0");
	}

	@Test
	void importWithAccruedInterestAndCorrectSettlement() throws Exception {
		UUID accountId = createAccount("Accrued import", "OTHER", "RUB");
		UUID ofzId = createInstrument("OFZIMP", "OFZ Import", "BOND", "RUB");

		MvcResult preview = mockMvc.perform(post("/api/operation-imports/preview")
						.contentType(MediaType.APPLICATION_JSON)
						.content(previewJson(accountId, """
								[
								  {
								    "sourceOperationId": "ai-dep",
								    "sourceOrder": 1,
								    "occurredAt": "2026-03-01T09:00:00Z",
								    "type": "DEPOSIT",
								    "amount": 100000,
								    "currency": "RUB"
								  },
								  {
								    "sourceOperationId": "ai-buy",
								    "sourceOrder": 2,
								    "occurredAt": "2026-03-02T09:00:00Z",
								    "type": "BUY",
								    "instrumentId": "%s",
								    "quantity": 44,
								    "unitPrice": 970.99,
								    "accruedInterest": 1247.84,
								    "settlementAmount": 43971.40,
								    "fee": 0,
								    "currency": "RUB"
								  }
								]
								""".formatted(ofzId))))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.confirmable").value(true))
				.andExpect(jsonPath("$.items[1].accruedInterest").value(1247.84))
				.andExpect(jsonPath("$.items[1].settlementAmount").value(43971.40))
				.andReturn();

		UUID batchId = UUID.fromString(objectMapper.readTree(preview.getResponse().getContentAsString()).get("id").asText());
		mockMvc.perform(post("/api/operation-imports/{id}/confirm", batchId))
				.andExpect(status().isOk());

		PortfolioOperation buy = operationRepository.findAllByAccountIdOrdered(accountId).stream()
				.filter(o -> o.getType().name().equals("BUY"))
				.findFirst()
				.orElseThrow();
		assertThat(buy.getAmount()).isEqualByComparingTo("42723.56");
		assertThat(buy.getAccruedInterest()).isEqualByComparingTo("1247.84");
		assertThat(buy.getSettlementAmount()).isEqualByComparingTo("43971.40");
	}

	@Test
	void importIncorrectSettlementIsInvalid() throws Exception {
		UUID accountId = createAccount("Bad settlement", "OTHER", "RUB");
		UUID ofzId = createInstrument("OFZBAD", "OFZ Bad", "BOND", "RUB");

		mockMvc.perform(post("/api/operation-imports/preview")
						.contentType(MediaType.APPLICATION_JSON)
						.content(previewJson(accountId, """
								[{
								  "sourceOperationId": "bad-settle",
								  "sourceOrder": 1,
								  "occurredAt": "2026-03-02T09:00:00Z",
								  "type": "BUY",
								  "instrumentId": "%s",
								  "quantity": 44,
								  "unitPrice": 970.99,
								  "accruedInterest": 1247.84,
								  "settlementAmount": 43971.41,
								  "fee": 0,
								  "currency": "RUB"
								}]
								""".formatted(ofzId))))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.confirmable").value(false))
				.andExpect(jsonPath("$.items[0].status").value("INVALID"))
				.andExpect(jsonPath("$.items[0].errorCode").value("OPERATION_SETTLEMENT_AMOUNT_INCONSISTENT"));
	}

	@Test
	void parentSourceOperationIdSavedAndParentExternalIdAfterConfirm() throws Exception {
		UUID accountId = createAccount("Parent fee", "OTHER", "RUB");
		UUID instrumentId = createInstrument("PFEE", "Parent Fee Stock", "STOCK", "RUB");

		MvcResult preview = mockMvc.perform(post("/api/operation-imports/preview")
						.contentType(MediaType.APPLICATION_JSON)
						.content(previewJson(accountId, """
								[
								  {
								    "sourceOperationId": "pf-dep",
								    "sourceOrder": 1,
								    "occurredAt": "2026-04-01T09:00:00Z",
								    "type": "DEPOSIT",
								    "amount": 100000,
								    "currency": "RUB"
								  },
								  {
								    "sourceOperationId": "pf-buy",
								    "sourceOrder": 2,
								    "occurredAt": "2026-04-02T09:00:00Z",
								    "type": "BUY",
								    "instrumentId": "%s",
								    "quantity": 10,
								    "unitPrice": 1000,
								    "fee": 0,
								    "currency": "RUB"
								  },
								  {
								    "sourceOperationId": "pf-fee",
								    "sourceOrder": 3,
								    "occurredAt": "2026-04-02T09:00:01Z",
								    "type": "FEE",
								    "amount": 15,
								    "currency": "RUB",
								    "parentSourceOperationId": "pf-buy"
								  }
								]
								""".formatted(instrumentId))))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.confirmable").value(true))
				.andExpect(jsonPath("$.items[2].parentSourceOperationId").value("pf-buy"))
				.andReturn();

		UUID batchId = UUID.fromString(objectMapper.readTree(preview.getResponse().getContentAsString()).get("id").asText());
		mockMvc.perform(post("/api/operation-imports/{id}/confirm", batchId))
				.andExpect(status().isOk());

		PortfolioOperation fee = operationRepository.findAllByAccountIdOrdered(accountId).stream()
				.filter(o -> o.getType().name().equals("FEE"))
				.findFirst()
				.orElseThrow();
		assertThat(fee.getParentExternalId()).isEqualTo("pf-buy");
		assertThat(fee.getExternalId()).isEqualTo("pf-fee");
	}

	@Test
	void parentSellInlineFeePlusEqualChildFee_duplicateFeeMarkedConflict_batchStillConfirmable() throws Exception {
		UUID accountId = createAccount("Dup fee", "OTHER", "RUB");
		UUID instrumentId = createInstrument("DUPF", "Dup Fee Stock", "STOCK", "RUB");

		long before = operationRepository.countByAccountId(accountId);

		mockMvc.perform(post("/api/operation-imports/preview")
						.contentType(MediaType.APPLICATION_JSON)
						.content(previewJson(accountId, """
								[
								  {
								    "sourceOperationId": "dup-dep",
								    "sourceOrder": 1,
								    "occurredAt": "2026-05-01T09:00:00Z",
								    "type": "DEPOSIT",
								    "amount": 100000,
								    "currency": "RUB"
								  },
								  {
								    "sourceOperationId": "dup-buy",
								    "sourceOrder": 2,
								    "occurredAt": "2026-05-01T10:00:00Z",
								    "type": "BUY",
								    "instrumentId": "%s",
								    "quantity": 10,
								    "unitPrice": 100,
								    "fee": 0,
								    "currency": "RUB"
								  },
								  {
								    "sourceOperationId": "dup-sell",
								    "sourceOrder": 3,
								    "occurredAt": "2026-05-02T09:00:00Z",
								    "type": "SELL",
								    "instrumentId": "%s",
								    "quantity": 1,
								    "unitPrice": 100,
								    "fee": 15,
								    "currency": "RUB"
								  },
								  {
								    "sourceOperationId": "dup-fee",
								    "sourceOrder": 4,
								    "occurredAt": "2026-05-02T09:00:01Z",
								    "type": "FEE",
								    "amount": 15,
								    "currency": "RUB",
								    "parentSourceOperationId": "dup-sell"
								  }
								]
								""".formatted(instrumentId, instrumentId))))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.confirmable").value(true))
				.andExpect(jsonPath("$.newItems").value(2))
				.andExpect(jsonPath("$.items[2].errorCode").value("DUPLICATE_FEE_REPRESENTATION"))
				.andExpect(jsonPath("$.items[3].errorCode").value("DUPLICATE_FEE_REPRESENTATION"));

		assertThat(operationRepository.countByAccountId(accountId)).isEqualTo(before);
	}

	@Test
	void parentFeeZeroPlusChildFeeIsValid() throws Exception {
		UUID accountId = createAccount("Variant B", "OTHER", "RUB");
		UUID instrumentId = createInstrument("VARB", "Variant B Stock", "STOCK", "RUB");

		MvcResult preview = mockMvc.perform(post("/api/operation-imports/preview")
						.contentType(MediaType.APPLICATION_JSON)
						.content(previewJson(accountId, """
								[
								  {
								    "sourceOperationId": "vb-dep",
								    "sourceOrder": 1,
								    "occurredAt": "2026-06-01T09:00:00Z",
								    "type": "DEPOSIT",
								    "amount": 100000,
								    "currency": "RUB"
								  },
								  {
								    "sourceOperationId": "vb-buy",
								    "sourceOrder": 2,
								    "occurredAt": "2026-06-02T09:00:00Z",
								    "type": "BUY",
								    "instrumentId": "%s",
								    "quantity": 5,
								    "unitPrice": 1000,
								    "fee": 0,
								    "currency": "RUB"
								  },
								  {
								    "sourceOperationId": "vb-fee",
								    "sourceOrder": 3,
								    "occurredAt": "2026-06-02T09:00:01Z",
								    "type": "FEE",
								    "amount": 12,
								    "currency": "RUB",
								    "parentSourceOperationId": "vb-buy"
								  }
								]
								""".formatted(instrumentId))))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.confirmable").value(true))
				.andReturn();

		UUID batchId = UUID.fromString(objectMapper.readTree(preview.getResponse().getContentAsString()).get("id").asText());
		mockMvc.perform(post("/api/operation-imports/{id}/confirm", batchId))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("CONFIRMED"));
	}

	@Test
	void selfParentReferenceRejected() throws Exception {
		UUID accountId = createAccount("Self parent", "OTHER", "RUB");

		mockMvc.perform(post("/api/operation-imports/preview")
						.contentType(MediaType.APPLICATION_JSON)
						.content(previewJson(accountId, """
								[{
								  "sourceOperationId": "self-fee",
								  "sourceOrder": 1,
								  "occurredAt": "2026-07-01T09:00:00Z",
								  "type": "FEE",
								  "amount": 10,
								  "currency": "RUB",
								  "parentSourceOperationId": "self-fee"
								}]
								""")))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.confirmable").value(false))
				.andExpect(jsonPath("$.items[0].errorCode").value("INVALID_PARENT_REFERENCE"));
	}

	@Test
	void depositCurrencyMayDifferFromAccountBase() throws Exception {
		UUID accountId = createAccount("CNY deposit on RUB", "OTHER", "RUB");

		mockMvc.perform(post("/api/operations")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "accountId": "%s",
								  "occurredAt": "2024-09-01T10:00:00Z",
								  "type": "DEPOSIT",
								  "amount": 1000,
								  "currency": "CNY"
								}
								""".formatted(accountId)))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.currency").value("CNY"));
	}

	@Test
	void buyCurrencyMustMatchInstrument() throws Exception {
		UUID accountId = createAccount("Buy currency", "OTHER", "RUB");
		UUID instrumentId = createInstrument("RUBS", "RUB Stock", "STOCK", "RUB");

		createOperation("""
				{
				  "accountId": "%s",
				  "occurredAt": "2024-09-01T09:00:00Z",
				  "type": "DEPOSIT",
				  "amount": 10000,
				  "currency": "USD"
				}
				""".formatted(accountId));

		mockMvc.perform(post("/api/operations")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "accountId": "%s",
								  "instrumentId": "%s",
								  "occurredAt": "2024-09-01T10:00:00Z",
								  "type": "BUY",
								  "quantity": 1,
								  "unitPrice": 100,
								  "currency": "USD"
								}
								""".formatted(accountId, instrumentId)))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("OPERATION_INSTRUMENT_CURRENCY_MISMATCH"));
	}

	@Test
	void feeWithInstrumentMayUseDifferentCurrency() throws Exception {
		UUID accountId = createAccount("Fee currency", "OTHER", "RUB");
		UUID instrumentId = createInstrument("FEEI", "Fee Instrument", "STOCK", "RUB");

		createOperation("""
				{
				  "accountId": "%s",
				  "occurredAt": "2024-09-01T09:00:00Z",
				  "type": "DEPOSIT",
				  "amount": 100,
				  "currency": "USD"
				}
				""".formatted(accountId));

		mockMvc.perform(post("/api/operations")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "accountId": "%s",
								  "instrumentId": "%s",
								  "occurredAt": "2024-09-01T10:00:00Z",
								  "type": "FEE",
								  "amount": 5,
								  "currency": "USD"
								}
								""".formatted(accountId, instrumentId)))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.currency").value("USD"))
				.andExpect(jsonPath("$.instrumentId").value(instrumentId.toString()));
	}

	@Test
	void importPreviewPersistsFullyNormalizedMonetaryFields() throws Exception {
		UUID accountId = createAccount("Preview normalize all", "OTHER", "RUB");
		UUID instrumentId = createInstrument("PREVQ", "Preview Qty", "STOCK", "RUB");

		MvcResult preview = mockMvc.perform(post("/api/operation-imports/preview")
						.contentType(MediaType.APPLICATION_JSON)
						.content(previewJson(accountId, """
								[
								  {
								    "sourceOperationId": "pq-dep",
								    "sourceOrder": 1,
								    "occurredAt": "2026-08-01T09:00:00Z",
								    "type": "DEPOSIT",
								    "amount": 100000,
								    "currency": "RUB"
								  },
								  {
								    "sourceOperationId": "pq-buy",
								    "sourceOrder": 2,
								    "occurredAt": "2026-08-02T09:00:00Z",
								    "type": "BUY",
								    "instrumentId": "%s",
								    "quantity": 0.7973782871,
								    "unitPrice": 499.91955557,
								    "accruedInterest": 1.23456789,
								    "fee": 0.100000001,
								    "currency": "RUB"
								  }
								]
								""".formatted(instrumentId))))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.confirmable").value(true))
				.andReturn();

		JsonNode body = objectMapper.readTree(preview.getResponse().getContentAsString());
		UUID batchId = UUID.fromString(body.get("id").asText());
		JsonNode buyItem = body.get("items").get(1);

		BigDecimal previewQty = new BigDecimal(buyItem.get("quantity").asText());
		BigDecimal previewPrice = new BigDecimal(buyItem.get("unitPrice").asText());
		BigDecimal previewAmount = new BigDecimal(buyItem.get("amount").asText());
		BigDecimal previewAccrued = new BigDecimal(buyItem.get("accruedInterest").asText());
		BigDecimal previewSettlement = new BigDecimal(buyItem.get("settlementAmount").asText());
		BigDecimal previewFee = new BigDecimal(buyItem.get("fee").asText());

		assertThat(previewQty).isEqualByComparingTo("0.79737829");
		assertThat(previewPrice).isEqualByComparingTo("499.91955557");
		assertThat(previewAmount).isEqualByComparingTo(
				com.evinfraspace.CapitalTracker.common.MoneyMath.multiplyMoney(previewQty, previewPrice)
		);
		assertThat(previewAmount).isEqualByComparingTo("398.63");
		assertThat(previewAccrued).isEqualByComparingTo("1.23");
		assertThat(previewSettlement).isEqualByComparingTo("399.86");
		assertThat(previewFee).isEqualByComparingTo("0.10");

		OperationImportItem stored = importItemRepository.findByBatchIdOrderByRowNumberAsc(batchId).stream()
				.filter(i -> "pq-buy".equals(i.getSourceOperationId()))
				.findFirst()
				.orElseThrow();
		assertThat(stored.getQuantity()).isEqualByComparingTo(previewQty);
		assertThat(stored.getUnitPrice()).isEqualByComparingTo(previewPrice);
		assertThat(stored.getAmount()).isEqualByComparingTo(previewAmount);
		assertThat(stored.getAccruedInterest()).isEqualByComparingTo(previewAccrued);
		assertThat(stored.getSettlementAmount()).isEqualByComparingTo(previewSettlement);
		assertThat(stored.getFee()).isEqualByComparingTo(previewFee);
	}

	@Test
	void importPreviewAndConfirmAreMonetarilyIdentical() throws Exception {
		UUID accountId = createAccount("Preview=Confirm", "OTHER", "RUB");
		UUID instrumentId = createInstrument("IDEQ", "Identity Qty", "STOCK", "RUB");

		MvcResult preview = mockMvc.perform(post("/api/operation-imports/preview")
						.contentType(MediaType.APPLICATION_JSON)
						.content(previewJson(accountId, """
								[
								  {
								    "sourceOperationId": "id-dep",
								    "sourceOrder": 1,
								    "occurredAt": "2026-08-10T09:00:00Z",
								    "type": "DEPOSIT",
								    "amount": 100000,
								    "currency": "RUB"
								  },
								  {
								    "sourceOperationId": "id-buy",
								    "sourceOrder": 2,
								    "occurredAt": "2026-08-11T09:00:00Z",
								    "type": "BUY",
								    "instrumentId": "%s",
								    "quantity": 0.7973782871,
								    "unitPrice": 499.91955557,
								    "accruedInterest": 12.345,
								    "fee": 1.999,
								    "currency": "RUB"
								  }
								]
								""".formatted(instrumentId))))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.confirmable").value(true))
				.andReturn();

		JsonNode buyPreview = objectMapper.readTree(preview.getResponse().getContentAsString()).get("items").get(1);
		UUID batchId = UUID.fromString(objectMapper.readTree(preview.getResponse().getContentAsString()).get("id").asText());

		BigDecimal q = new BigDecimal(buyPreview.get("quantity").asText());
		BigDecimal p = new BigDecimal(buyPreview.get("unitPrice").asText());
		BigDecimal amount = new BigDecimal(buyPreview.get("amount").asText());
		BigDecimal accrued = new BigDecimal(buyPreview.get("accruedInterest").asText());
		BigDecimal settlement = new BigDecimal(buyPreview.get("settlementAmount").asText());
		BigDecimal fee = new BigDecimal(buyPreview.get("fee").asText());

		mockMvc.perform(post("/api/operation-imports/{id}/confirm", batchId))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("CONFIRMED"));

		PortfolioOperation buy = operationRepository.findAllByAccountIdOrdered(accountId).stream()
				.filter(op -> "id-buy".equals(op.getExternalId()))
				.findFirst()
				.orElseThrow();

		assertThat(buy.getQuantity()).isEqualByComparingTo(q);
		assertThat(buy.getUnitPrice()).isEqualByComparingTo(p);
		assertThat(buy.getAmount()).isEqualByComparingTo(amount);
		assertThat(buy.getAccruedInterest()).isEqualByComparingTo(accrued);
		assertThat(buy.getSettlementAmount()).isEqualByComparingTo(settlement);
		assertThat(buy.getFee()).isEqualByComparingTo(fee);
		assertThat(buy.getAmount()).isEqualByComparingTo("398.63");
		assertThat(buy.getAmount()).isEqualByComparingTo(
				com.evinfraspace.CapitalTracker.common.MoneyMath.multiplyMoney(buy.getQuantity(), buy.getUnitPrice())
		);
	}

	@Test
	void clientSettlementFromUnnormalizedInputsRejected_normalizedSettlementAccepted() throws Exception {
		UUID accountId = createAccount("Settle normalize", "OTHER", "RUB");
		UUID instrumentId = createInstrument("SETN", "Settle Norm", "STOCK", "RUB");

		mockMvc.perform(post("/api/operation-imports/preview")
						.contentType(MediaType.APPLICATION_JSON)
						.content(previewJson(accountId, """
								[{
								  "sourceOperationId": "sn-bad",
								  "sourceOrder": 1,
								  "occurredAt": "2026-08-20T09:00:00Z",
								  "type": "BUY",
								  "instrumentId": "%s",
								  "quantity": 0.7973782871,
								  "unitPrice": 499.91955557,
								  "settlementAmount": 398.62,
								  "fee": 0,
								  "currency": "RUB"
								}]
								""".formatted(instrumentId))))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.confirmable").value(false))
				.andExpect(jsonPath("$.items[0].status").value("INVALID"))
				.andExpect(jsonPath("$.items[0].errorCode").value("OPERATION_SETTLEMENT_AMOUNT_INCONSISTENT"));

		MvcResult ok = mockMvc.perform(post("/api/operation-imports/preview")
						.contentType(MediaType.APPLICATION_JSON)
						.content(previewJson(accountId, """
								[
								  {
								    "sourceOperationId": "sn-dep",
								    "sourceOrder": 1,
								    "occurredAt": "2026-08-20T08:00:00Z",
								    "type": "DEPOSIT",
								    "amount": 100000,
								    "currency": "RUB"
								  },
								  {
								    "sourceOperationId": "sn-ok",
								    "sourceOrder": 2,
								    "occurredAt": "2026-08-20T09:00:00Z",
								    "type": "BUY",
								    "instrumentId": "%s",
								    "quantity": 0.7973782871,
								    "unitPrice": 499.91955557,
								    "settlementAmount": 398.63,
								    "fee": 0,
								    "currency": "RUB"
								  }
								]
								""".formatted(instrumentId))))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.confirmable").value(true))
				.andExpect(jsonPath("$.items[1].settlementAmount").value(398.63))
				.andReturn();

		JsonNode okBuy = objectMapper.readTree(ok.getResponse().getContentAsString()).get("items").get(1);
		assertThat(new BigDecimal(okBuy.get("quantity").asText())).isEqualByComparingTo("0.79737829");
		assertThat(new BigDecimal(okBuy.get("settlementAmount").asText())).isEqualByComparingTo("398.63");

		UUID batchId = UUID.fromString(objectMapper.readTree(ok.getResponse().getContentAsString()).get("id").asText());
		mockMvc.perform(post("/api/operation-imports/{id}/confirm", batchId))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("CONFIRMED"));
	}

	@Test
	void duplicateFeeDetectedAfterFeeNormalization() throws Exception {
		UUID accountId = createAccount("Dup fee scale", "OTHER", "RUB");
		UUID instrumentId = createInstrument("DUPS", "Dup Scale", "STOCK", "RUB");

		long before = operationRepository.countByAccountId(accountId);

		mockMvc.perform(post("/api/operation-imports/preview")
						.contentType(MediaType.APPLICATION_JSON)
						.content(previewJson(accountId, """
								[
								  {
								    "sourceOperationId": "dfs-dep",
								    "sourceOrder": 1,
								    "occurredAt": "2026-09-01T09:00:00Z",
								    "type": "DEPOSIT",
								    "amount": 100000,
								    "currency": "RUB"
								  },
								  {
								    "sourceOperationId": "dfs-buy",
								    "sourceOrder": 2,
								    "occurredAt": "2026-09-01T10:00:00Z",
								    "type": "BUY",
								    "instrumentId": "%s",
								    "quantity": 10,
								    "unitPrice": 100,
								    "fee": 0,
								    "currency": "RUB"
								  },
								  {
								    "sourceOperationId": "dfs-sell",
								    "sourceOrder": 3,
								    "occurredAt": "2026-09-02T09:00:00Z",
								    "type": "SELL",
								    "instrumentId": "%s",
								    "quantity": 1,
								    "unitPrice": 100,
								    "fee": 128.170000001,
								    "currency": "RUB"
								  },
								  {
								    "sourceOperationId": "dfs-fee",
								    "sourceOrder": 4,
								    "occurredAt": "2026-09-02T09:00:01Z",
								    "type": "FEE",
								    "amount": 128.17,
								    "currency": "RUB",
								    "parentSourceOperationId": "dfs-sell"
								  }
								]
								""".formatted(instrumentId, instrumentId))))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.confirmable").value(true))
				.andExpect(jsonPath("$.newItems").value(2))
				.andExpect(jsonPath("$.items[2].errorCode").value("DUPLICATE_FEE_REPRESENTATION"))
				.andExpect(jsonPath("$.items[3].errorCode").value("DUPLICATE_FEE_REPRESENTATION"))
				.andExpect(jsonPath("$.items[2].fee").value(128.17));

		assertThat(operationRepository.countByAccountId(accountId)).isEqualTo(before);
	}

	private String previewJson(UUID accountId, String operationsArray) {
		return """
				{
				  "accountId": "%s",
				  "operations": %s
				}
				""".formatted(accountId, operationsArray);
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
}
