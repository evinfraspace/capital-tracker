package com.evinfraspace.CapitalTracker.account;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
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
class AccountOpeningSnapshotIntegrationTest {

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
	void createSnapshot_withRubAndCnyCash() throws Exception {
		String suffix = UUID.randomUUID().toString().substring(0, 8);
		UUID accountId = createAccount("Open RUB+CNY " + suffix, "OTHER", "RUB");

		MvcResult result = putSnapshot(accountId, """
				{
				  "effectiveAt": "2026-01-01T00:00:00Z",
				  "source": "MANUAL",
				  "note": "test multi cash",
				  "cashBalances": [
				    {"currency":"RUB","amount":80000},
				    {"currency":"CNY","amount":500}
				  ],
				  "positions": []
				}
				""")
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.source").value("MANUAL"))
				.andExpect(jsonPath("$.cashBalances.length()").value(2))
				.andReturn();

		JsonNode body = objectMapper.readTree(result.getResponse().getContentAsString());
		assertThat(body.get("brokerAccountId").asText()).isEqualTo(accountId.toString());
		assertCashAmount(body, "RUB", "80000");
		assertCashAmount(body, "CNY", "500");
	}

	@Test
	void createSnapshot_withMultiplePositions() throws Exception {
		String suffix = UUID.randomUUID().toString().substring(0, 8);
		UUID accountId = createAccount("Open multi pos " + suffix, "OTHER", "RUB");
		UUID a = createInstrument("OPA" + suffix, "Open A", "STOCK", "RUB");
		UUID b = createInstrument("OPB" + suffix, "Open B", "STOCK", "RUB");

		MvcResult result = putSnapshot(accountId, """
				{
				  "effectiveAt": "2026-01-01T00:00:00Z",
				  "source": "MANUAL",
				  "note": "positions",
				  "cashBalances": [{"currency":"RUB","amount":1000}],
				  "positions": [
				    {"instrumentId":"%s","quantity":10,"valuationUnitPrice":100},
				    {"instrumentId":"%s","quantity":5,"valuationUnitPrice":200.50}
				  ]
				}
				""".formatted(a, b))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.positions.length()").value(2))
				.andReturn();

		JsonNode body = objectMapper.readTree(result.getResponse().getContentAsString());
		assertThat(body.get("positions")).hasSize(2);
	}

	@Test
	void oneSnapshotPerAccount_putReplaces() throws Exception {
		String suffix = UUID.randomUUID().toString().substring(0, 8);
		UUID accountId = createAccount("Open replace " + suffix, "OTHER", "RUB");

		MvcResult first = putSnapshot(accountId, """
				{
				  "effectiveAt": "2026-01-01T00:00:00Z",
				  "source": "MANUAL",
				  "note": "v1",
				  "cashBalances": [{"currency":"RUB","amount":50000}],
				  "positions": []
				}
				""")
				.andExpect(status().isOk())
				.andReturn();
		UUID snapshotId = UUID.fromString(
				objectMapper.readTree(first.getResponse().getContentAsString()).get("id").asText()
		);

		MvcResult second = putSnapshot(accountId, """
				{
				  "effectiveAt": "2026-02-01T00:00:00Z",
				  "source": "MANUAL",
				  "note": "v2",
				  "cashBalances": [{"currency":"RUB","amount":90000}],
				  "positions": []
				}
				""")
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.note").value("v2"))
				.andExpect(jsonPath("$.id").value(snapshotId.toString()))
				.andReturn();

		JsonNode body = objectMapper.readTree(second.getResponse().getContentAsString());
		assertCashAmount(body, "RUB", "90000");
		assertThat(body.get("effectiveAt").asText()).startsWith("2026-02-01");
	}

	@Test
	void duplicateCurrency_rejected() throws Exception {
		String suffix = UUID.randomUUID().toString().substring(0, 8);
		UUID accountId = createAccount("Open dup cur " + suffix, "OTHER", "RUB");

		putSnapshot(accountId, """
				{
				  "effectiveAt": "2026-01-01T00:00:00Z",
				  "source": "MANUAL",
				  "cashBalances": [
				    {"currency":"RUB","amount":1000},
				    {"currency":"RUB","amount":2000}
				  ],
				  "positions": []
				}
				""")
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("OPENING_SNAPSHOT_DUPLICATE_CURRENCY"));
	}

	@Test
	void duplicateInstrument_rejected() throws Exception {
		String suffix = UUID.randomUUID().toString().substring(0, 8);
		UUID accountId = createAccount("Open dup inst " + suffix, "OTHER", "RUB");
		UUID instrumentId = createInstrument("OPD" + suffix, "Dup Inst", "STOCK", "RUB");

		putSnapshot(accountId, """
				{
				  "effectiveAt": "2026-01-01T00:00:00Z",
				  "source": "MANUAL",
				  "cashBalances": [],
				  "positions": [
				    {"instrumentId":"%s","quantity":1,"valuationUnitPrice":10},
				    {"instrumentId":"%s","quantity":2,"valuationUnitPrice":20}
				  ]
				}
				""".formatted(instrumentId, instrumentId))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("OPENING_SNAPSHOT_DUPLICATE_INSTRUMENT"));
	}

	@Test
	void negativeOrZeroCashQtyPrice_rejected() throws Exception {
		String suffix = UUID.randomUUID().toString().substring(0, 8);
		UUID accountId = createAccount("Open invalid nums " + suffix, "OTHER", "RUB");
		UUID instrumentId = createInstrument("OPZ" + suffix, "Zero Inst", "STOCK", "RUB");

		putSnapshot(accountId, """
				{
				  "effectiveAt": "2026-01-01T00:00:00Z",
				  "source": "MANUAL",
				  "cashBalances": [{"currency":"RUB","amount":0}],
				  "positions": []
				}
				""")
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("OPENING_SNAPSHOT_CASH_INVALID"));

		putSnapshot(accountId, """
				{
				  "effectiveAt": "2026-01-01T00:00:00Z",
				  "source": "MANUAL",
				  "cashBalances": [{"currency":"RUB","amount":-100}],
				  "positions": []
				}
				""")
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("OPENING_SNAPSHOT_CASH_INVALID"));

		putSnapshot(accountId, """
				{
				  "effectiveAt": "2026-01-01T00:00:00Z",
				  "source": "MANUAL",
				  "cashBalances": [],
				  "positions": [{"instrumentId":"%s","quantity":0,"valuationUnitPrice":10}]
				}
				""".formatted(instrumentId))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("OPENING_SNAPSHOT_POSITION_INVALID"));

		putSnapshot(accountId, """
				{
				  "effectiveAt": "2026-01-01T00:00:00Z",
				  "source": "MANUAL",
				  "cashBalances": [],
				  "positions": [{"instrumentId":"%s","quantity":1,"valuationUnitPrice":0}]
				}
				""".formatted(instrumentId))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("OPENING_SNAPSHOT_POSITION_INVALID"));
	}

	@Test
	void replaceIsAtomic_failedReplaceKeepsOldSnapshot() throws Exception {
		String suffix = UUID.randomUUID().toString().substring(0, 8);
		UUID accountId = createAccount("Open atomic " + suffix, "OTHER", "RUB");
		UUID instrumentId = createInstrument("OPA" + suffix, "Atomic Stock", "STOCK", "RUB");

		putSnapshot(accountId, """
				{
				  "effectiveAt": "2026-01-01T00:00:00Z",
				  "source": "MANUAL",
				  "note": "keep-me",
				  "cashBalances": [{"currency":"RUB","amount":10000}],
				  "positions": [{"instrumentId":"%s","quantity":10,"valuationUnitPrice":100}]
				}
				""".formatted(instrumentId))
				.andExpect(status().isOk());

		createOperation("""
				{
				  "accountId": "%s",
				  "instrumentId": "%s",
				  "occurredAt": "2026-01-10T10:00:00Z",
				  "type": "SELL",
				  "quantity": 5,
				  "unitPrice": 100,
				  "amount": 500,
				  "currency": "RUB",
				  "externalId": "atomic-sell-%s"
				}
				""".formatted(accountId, instrumentId, suffix));

		// New snapshot without the position would make existing SELL invalid.
		putSnapshot(accountId, """
				{
				  "effectiveAt": "2026-01-01T00:00:00Z",
				  "source": "MANUAL",
				  "note": "should-not-apply",
				  "cashBalances": [{"currency":"RUB","amount":10000}],
				  "positions": []
				}
				""")
				.andExpect(status().isConflict());

		MvcResult get = mockMvc.perform(get("/api/accounts/{id}/opening-snapshot", accountId))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.note").value("keep-me"))
				.andExpect(jsonPath("$.positions.length()").value(1))
				.andReturn();
		JsonNode body = objectMapper.readTree(get.getResponse().getContentAsString());
		assertCashAmount(body, "RUB", "10000");
	}

	@Test
	void getMissing_returns204() throws Exception {
		String suffix = UUID.randomUUID().toString().substring(0, 8);
		UUID accountId = createAccount("Open missing " + suffix, "OTHER", "RUB");

		mockMvc.perform(get("/api/accounts/{id}/opening-snapshot", accountId))
				.andExpect(status().isNoContent());
	}

	@Test
	void put_createsAndReplaces() throws Exception {
		String suffix = UUID.randomUUID().toString().substring(0, 8);
		UUID accountId = createAccount("Open put " + suffix, "OTHER", "RUB");

		mockMvc.perform(get("/api/accounts/{id}/opening-snapshot", accountId))
				.andExpect(status().isNoContent());

		putSnapshot(accountId, """
				{
				  "effectiveAt": "2026-01-01T00:00:00Z",
				  "source": "MANUAL",
				  "cashBalances": [{"currency":"RUB","amount":1000}],
				  "positions": []
				}
				""")
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.cashBalances[0].amount").value(1000.0));

		putSnapshot(accountId, """
				{
				  "effectiveAt": "2026-01-01T00:00:00Z",
				  "source": "MANUAL",
				  "cashBalances": [{"currency":"RUB","amount":2500}],
				  "positions": []
				}
				""")
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.cashBalances[0].amount").value(2500.0));
	}

	@Test
	void delete_succeedsWhenHistoryValidFromZero() throws Exception {
		String suffix = UUID.randomUUID().toString().substring(0, 8);
		UUID accountId = createAccount("Open del ok " + suffix, "OTHER", "RUB");

		putSnapshot(accountId, """
				{
				  "effectiveAt": "2026-01-01T00:00:00Z",
				  "source": "MANUAL",
				  "cashBalances": [{"currency":"RUB","amount":50000}],
				  "positions": []
				}
				""")
				.andExpect(status().isOk());

		createOperation("""
				{
				  "accountId": "%s",
				  "occurredAt": "2026-01-05T10:00:00Z",
				  "type": "DEPOSIT",
				  "amount": 1000,
				  "currency": "RUB",
				  "externalId": "del-ok-dep-%s"
				}
				""".formatted(accountId, suffix));

		mockMvc.perform(delete("/api/accounts/{id}/opening-snapshot", accountId))
				.andExpect(status().isNoContent());

		mockMvc.perform(get("/api/accounts/{id}/opening-snapshot", accountId))
				.andExpect(status().isNoContent());
	}

	@Test
	void delete_failsWhenSellNeedsOpening_andKeepsSnapshot() throws Exception {
		String suffix = UUID.randomUUID().toString().substring(0, 8);
		UUID accountId = createAccount("Open del sell " + suffix, "OTHER", "RUB");
		UUID instrumentId = createInstrument("OPS" + suffix, "Sell Needs Open", "STOCK", "RUB");

		putSnapshot(accountId, """
				{
				  "effectiveAt": "2026-01-01T00:00:00Z",
				  "source": "MANUAL",
				  "note": "required",
				  "cashBalances": [{"currency":"RUB","amount":1000}],
				  "positions": [{"instrumentId":"%s","quantity":10,"valuationUnitPrice":50}]
				}
				""".formatted(instrumentId))
				.andExpect(status().isOk());

		createOperation("""
				{
				  "accountId": "%s",
				  "instrumentId": "%s",
				  "occurredAt": "2026-01-10T10:00:00Z",
				  "type": "SELL",
				  "quantity": 3,
				  "unitPrice": 50,
				  "amount": 150,
				  "currency": "RUB",
				  "externalId": "del-sell-%s"
				}
				""".formatted(accountId, instrumentId, suffix));

		mockMvc.perform(delete("/api/accounts/{id}/opening-snapshot", accountId))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("OPENING_SNAPSHOT_REQUIRED_BY_EXISTING_HISTORY"));

		mockMvc.perform(get("/api/accounts/{id}/opening-snapshot", accountId))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.note").value("required"))
				.andExpect(jsonPath("$.positions.length()").value(1));
	}

	@Test
	void delete_failsWhenWithdrawalNeedsOpening_andKeepsSnapshot() throws Exception {
		String suffix = UUID.randomUUID().toString().substring(0, 8);
		UUID accountId = createAccount("Open del wd " + suffix, "OTHER", "RUB");

		putSnapshot(accountId, """
				{
				  "effectiveAt": "2026-01-01T00:00:00Z",
				  "source": "MANUAL",
				  "note": "cash-required",
				  "cashBalances": [{"currency":"RUB","amount":80000}],
				  "positions": []
				}
				""")
				.andExpect(status().isOk());

		createOperation("""
				{
				  "accountId": "%s",
				  "occurredAt": "2026-01-10T10:00:00Z",
				  "type": "WITHDRAWAL",
				  "amount": 10000,
				  "currency": "RUB",
				  "externalId": "del-wd-%s"
				}
				""".formatted(accountId, suffix));

		mockMvc.perform(delete("/api/accounts/{id}/opening-snapshot", accountId))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("OPENING_SNAPSHOT_REQUIRED_BY_EXISTING_HISTORY"));

		mockMvc.perform(get("/api/accounts/{id}/opening-snapshot", accountId))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.note").value("cash-required"));
	}

	@Test
	void manualSell_allowedViaOpeningPosition() throws Exception {
		String suffix = UUID.randomUUID().toString().substring(0, 8);
		UUID accountId = createAccount("Open sell ok " + suffix, "OTHER", "RUB");
		UUID instrumentId = createInstrument("OPX" + suffix, "Sell Open", "STOCK", "RUB");

		putSnapshot(accountId, """
				{
				  "effectiveAt": "2026-01-01T00:00:00Z",
				  "source": "MANUAL",
				  "cashBalances": [{"currency":"RUB","amount":100}],
				  "positions": [{"instrumentId":"%s","quantity":44,"valuationUnitPrice":965.30}]
				}
				""".formatted(instrumentId))
				.andExpect(status().isOk());

		createOperation("""
				{
				  "accountId": "%s",
				  "instrumentId": "%s",
				  "occurredAt": "2026-01-10T10:00:00Z",
				  "type": "SELL",
				  "quantity": 10,
				  "unitPrice": 970,
				  "amount": 9700,
				  "currency": "RUB",
				  "externalId": "open-sell-%s"
				}
				""".formatted(accountId, instrumentId, suffix));
	}

	@Test
	void manualWithdrawal_allowedViaOpeningCash() throws Exception {
		String suffix = UUID.randomUUID().toString().substring(0, 8);
		UUID accountId = createAccount("Open wd ok " + suffix, "OTHER", "RUB");

		putSnapshot(accountId, """
				{
				  "effectiveAt": "2026-01-01T00:00:00Z",
				  "source": "MANUAL",
				  "cashBalances": [{"currency":"RUB","amount":80000}],
				  "positions": []
				}
				""")
				.andExpect(status().isOk());

		createOperation("""
				{
				  "accountId": "%s",
				  "occurredAt": "2026-01-10T10:00:00Z",
				  "type": "WITHDRAWAL",
				  "amount": 25000,
				  "currency": "RUB",
				  "externalId": "open-wd-%s"
				}
				""".formatted(accountId, suffix));
	}

	@Test
	void manualOpAtOrBeforeEffectiveAt_rejected_andDoesNotChangeSnapshot() throws Exception {
		String suffix = UUID.randomUUID().toString().substring(0, 8);
		UUID accountId = createAccount("Open timing " + suffix, "OTHER", "RUB");

		MvcResult created = putSnapshot(accountId, """
				{
				  "effectiveAt": "2026-01-01T00:00:00Z",
				  "source": "MANUAL",
				  "note": "unchanged",
				  "cashBalances": [{"currency":"RUB","amount":50000}],
				  "positions": []
				}
				""")
				.andExpect(status().isOk())
				.andReturn();
		JsonNode before = objectMapper.readTree(created.getResponse().getContentAsString());
		long versionBefore = before.get("version").asLong();

		mockMvc.perform(post("/api/operations")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "accountId": "%s",
								  "occurredAt": "2026-01-01T00:00:00Z",
								  "type": "DEPOSIT",
								  "amount": 1000,
								  "currency": "RUB",
								  "externalId": "at-effective-%s"
								}
								""".formatted(accountId, suffix)))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("OPERATION_NOT_AFTER_OPENING_SNAPSHOT"));

		mockMvc.perform(post("/api/operations")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "accountId": "%s",
								  "occurredAt": "2025-12-31T23:59:59Z",
								  "type": "DEPOSIT",
								  "amount": 1000,
								  "currency": "RUB",
								  "externalId": "before-effective-%s"
								}
								""".formatted(accountId, suffix)))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("OPERATION_NOT_AFTER_OPENING_SNAPSHOT"));

		MvcResult after = mockMvc.perform(get("/api/accounts/{id}/opening-snapshot", accountId))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.note").value("unchanged"))
				.andReturn();
		JsonNode snapshot = objectMapper.readTree(after.getResponse().getContentAsString());
		assertThat(snapshot.get("version").asLong()).isEqualTo(versionBefore);
		assertCashAmount(snapshot, "RUB", "50000");
	}

	@Test
	void accountWithoutSnapshot_worksAsBefore() throws Exception {
		String suffix = UUID.randomUUID().toString().substring(0, 8);
		UUID accountId = createAccount("Legacy no snap " + suffix, "OTHER", "RUB");

		createOperation("""
				{
				  "accountId": "%s",
				  "occurredAt": "2026-01-01T10:00:00Z",
				  "type": "DEPOSIT",
				  "amount": 10000,
				  "currency": "RUB",
				  "externalId": "legacy-dep-%s"
				}
				""".formatted(accountId, suffix));
		createOperation("""
				{
				  "accountId": "%s",
				  "occurredAt": "2026-01-02T10:00:00Z",
				  "type": "WITHDRAWAL",
				  "amount": 2000,
				  "currency": "RUB",
				  "externalId": "legacy-wd-%s"
				}
				""".formatted(accountId, suffix));

		mockMvc.perform(get("/api/portfolio/value")
						.param("accountId", accountId.toString())
						.param("date", "2026-01-02"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.cashBalance").value(8000.0))
				.andExpect(jsonPath("$.totalValue").value(8000.0));
	}

	@Test
	void cashRoundingToZero_rejectedAsCashInvalid_notDataConflict() throws Exception {
		String suffix = UUID.randomUUID().toString().substring(0, 8);
		UUID accountId = createAccount("Open cash round0 " + suffix, "OTHER", "RUB");

		putSnapshot(accountId, """
				{
				  "effectiveAt": "2026-01-01T00:00:00Z",
				  "source": "MANUAL",
				  "cashBalances": [{"currency":"RUB","amount":0.004}],
				  "positions": []
				}
				""")
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("OPENING_SNAPSHOT_CASH_INVALID"));
	}

	@Test
	void cashHalfUpRounding_persistsNormalizedAmount() throws Exception {
		String suffix = UUID.randomUUID().toString().substring(0, 8);
		UUID accountId = createAccount("Open cash round5 " + suffix, "OTHER", "RUB");

		MvcResult result = putSnapshot(accountId, """
				{
				  "effectiveAt": "2026-01-01T00:00:00Z",
				  "source": "MANUAL",
				  "cashBalances": [{"currency":"RUB","amount":0.005}],
				  "positions": []
				}
				""")
				.andExpect(status().isOk())
				.andReturn();

		JsonNode body = objectMapper.readTree(result.getResponse().getContentAsString());
		// MoneyMath.money uses scale 2 HALF_UP: 0.005 → 0.01
		assertCashAmount(body, "RUB", "0.01");
	}

	@Test
	void quantityRoundingToZero_rejectedAsPositionInvalid() throws Exception {
		String suffix = UUID.randomUUID().toString().substring(0, 8);
		UUID accountId = createAccount("Open qty round0 " + suffix, "OTHER", "RUB");
		UUID instrumentId = createInstrument("OQZ" + suffix, "Qty Zero", "STOCK", "RUB");

		putSnapshot(accountId, """
				{
				  "effectiveAt": "2026-01-01T00:00:00Z",
				  "source": "MANUAL",
				  "cashBalances": [],
				  "positions": [{"instrumentId":"%s","quantity":0.000000001,"valuationUnitPrice":10}]
				}
				""".formatted(instrumentId))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("OPENING_SNAPSHOT_POSITION_INVALID"));
	}

	@Test
	void valuationPriceRoundingToZero_rejectedAsPositionInvalid() throws Exception {
		String suffix = UUID.randomUUID().toString().substring(0, 8);
		UUID accountId = createAccount("Open price round0 " + suffix, "OTHER", "RUB");
		UUID instrumentId = createInstrument("OPZ" + suffix, "Price Zero", "STOCK", "RUB");

		putSnapshot(accountId, """
				{
				  "effectiveAt": "2026-01-01T00:00:00Z",
				  "source": "MANUAL",
				  "cashBalances": [],
				  "positions": [{"instrumentId":"%s","quantity":1,"valuationUnitPrice":0.000000001}]
				}
				""".formatted(instrumentId))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("OPENING_SNAPSHOT_POSITION_INVALID"));
	}

	@Test
	void invalidReplacementAfterRounding_keepsOldSnapshot() throws Exception {
		String suffix = UUID.randomUUID().toString().substring(0, 8);
		UUID accountId = createAccount("Open keep round " + suffix, "OTHER", "RUB");

		putSnapshot(accountId, """
				{
				  "effectiveAt": "2026-01-01T00:00:00Z",
				  "source": "MANUAL",
				  "note": "keep-normalized",
				  "cashBalances": [{"currency":"RUB","amount":1234.56}],
				  "positions": []
				}
				""")
				.andExpect(status().isOk());

		putSnapshot(accountId, """
				{
				  "effectiveAt": "2026-01-01T00:00:00Z",
				  "source": "MANUAL",
				  "note": "should-not-apply",
				  "cashBalances": [{"currency":"RUB","amount":0.004}],
				  "positions": []
				}
				""")
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("OPENING_SNAPSHOT_CASH_INVALID"));

		MvcResult get = mockMvc.perform(get("/api/accounts/{id}/opening-snapshot", accountId))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.note").value("keep-normalized"))
				.andReturn();
		JsonNode body = objectMapper.readTree(get.getResponse().getContentAsString());
		assertCashAmount(body, "RUB", "1234.56");
	}

	@Test
	void responseContainsOnlyNormalizedValues() throws Exception {
		String suffix = UUID.randomUUID().toString().substring(0, 8);
		UUID accountId = createAccount("Open norm resp " + suffix, "OTHER", "RUB");
		UUID instrumentId = createInstrument("ONR" + suffix, "Norm Resp", "STOCK", "RUB");

		MvcResult result = putSnapshot(accountId, """
				{
				  "effectiveAt": "2026-01-01T00:00:00Z",
				  "source": "MANUAL",
				  "cashBalances": [{"currency":"RUB","amount":100.125}],
				  "positions": [{"instrumentId":"%s","quantity":1.123456789,"valuationUnitPrice":10.123456789}]
				}
				""".formatted(instrumentId))
				.andExpect(status().isOk())
				.andReturn();

		JsonNode body = objectMapper.readTree(result.getResponse().getContentAsString());
		assertCashAmount(body, "RUB", "100.13");
		assertThat(new BigDecimal(body.get("positions").get(0).get("quantity").asText()))
				.isEqualByComparingTo("1.12345679");
		assertThat(new BigDecimal(body.get("positions").get(0).get("valuationUnitPrice").asText()))
				.isEqualByComparingTo("10.12345679");
	}

	private org.springframework.test.web.servlet.ResultActions putSnapshot(UUID accountId, String json)
			throws Exception {
		return mockMvc.perform(put("/api/accounts/{id}/opening-snapshot", accountId)
				.contentType(MediaType.APPLICATION_JSON)
				.content(json));
	}

	private void assertCashAmount(JsonNode body, String currency, String expected) {
		BigDecimal actual = null;
		for (JsonNode cash : body.get("cashBalances")) {
			if (currency.equals(cash.get("currency").asText())) {
				actual = new BigDecimal(cash.get("amount").asText());
				break;
			}
		}
		assertThat(actual).isNotNull();
		assertThat(actual).isEqualByComparingTo(expected);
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
