package com.evinfraspace.CapitalTracker.operationimport;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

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

import com.evinfraspace.CapitalTracker.operation.PortfolioOperationRepository;
import com.evinfraspace.CapitalTracker.support.PostgresTestcontainersConfiguration;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@SpringBootTest
@Import(PostgresTestcontainersConfiguration.class)
class OpeningSnapshotImportIntegrationTest {

	@Autowired
	private WebApplicationContext webApplicationContext;

	@Autowired
	private ObjectMapper objectMapper;

	@Autowired
	private PortfolioOperationRepository operationRepository;

	private MockMvc mockMvc;

	@BeforeEach
	void setUp() {
		mockMvc = MockMvcBuilders.webAppContextSetup(webApplicationContext).build();
	}

	@Test
	void previewSell_allowedWithOpeningPosition_isNewNotInvalid() throws Exception {
		String suffix = UUID.randomUUID().toString().substring(0, 8);
		UUID accountId = createAccount("Imp open sell " + suffix, "OTHER", "RUB");
		UUID instrumentId = createInstrument("IOS" + suffix, "Imp Open Sell", "STOCK", "RUB");

		JsonNode snapshot = putSnapshot(accountId, """
				{
				  "effectiveAt": "2026-01-01T00:00:00Z",
				  "source": "MANUAL",
				  "cashBalances": [{"currency":"RUB","amount":100}],
				  "positions": [{"instrumentId":"%s","quantity":44,"valuationUnitPrice":965.30}]
				}
				""".formatted(instrumentId));

		mockMvc.perform(post("/api/operation-imports/preview")
						.contentType(MediaType.APPLICATION_JSON)
						.content(previewJson(accountId, """
								[{
								  "sourceOperationId": "open-sell-1",
								  "sourceOrder": 1,
								  "occurredAt": "2026-01-10T09:00:00Z",
								  "type": "SELL",
								  "instrumentId": "%s",
								  "quantity": 10,
								  "unitPrice": 970,
								  "currency": "RUB"
								}]
								""".formatted(instrumentId))))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.confirmable").value(true))
				.andExpect(jsonPath("$.items[0].status").value("NEW"))
				.andExpect(jsonPath("$.items[0].errorCode").doesNotExist())
				.andExpect(jsonPath("$.openingSnapshotId").value(snapshot.get("id").asText()))
				.andExpect(jsonPath("$.openingSnapshotVersion").value(snapshot.get("version").asLong()));
	}

	@Test
	void previewWithdrawal_allowedWithOpeningCash() throws Exception {
		String suffix = UUID.randomUUID().toString().substring(0, 8);
		UUID accountId = createAccount("Imp open wd " + suffix, "OTHER", "RUB");

		putSnapshot(accountId, """
				{
				  "effectiveAt": "2026-01-01T00:00:00Z",
				  "source": "MANUAL",
				  "cashBalances": [{"currency":"RUB","amount":80000}],
				  "positions": []
				}
				""");

		mockMvc.perform(post("/api/operation-imports/preview")
						.contentType(MediaType.APPLICATION_JSON)
						.content(previewJson(accountId, """
								[{
								  "sourceOperationId": "open-wd-1",
								  "sourceOrder": 1,
								  "occurredAt": "2026-01-10T09:00:00Z",
								  "type": "WITHDRAWAL",
								  "amount": 25000,
								  "currency": "RUB"
								}]
								""")))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.confirmable").value(true))
				.andExpect(jsonPath("$.items[0].status").value("NEW"));
	}

	@Test
	void previewOpAtOrBeforeEffectiveAt_invalid() throws Exception {
		String suffix = UUID.randomUUID().toString().substring(0, 8);
		UUID accountId = createAccount("Imp open time " + suffix, "OTHER", "RUB");

		putSnapshot(accountId, """
				{
				  "effectiveAt": "2026-01-01T00:00:00Z",
				  "source": "MANUAL",
				  "cashBalances": [{"currency":"RUB","amount":50000}],
				  "positions": []
				}
				""");

		mockMvc.perform(post("/api/operation-imports/preview")
						.contentType(MediaType.APPLICATION_JSON)
						.content(previewJson(accountId, """
								[
								  {
								    "sourceOperationId": "at-open",
								    "sourceOrder": 1,
								    "occurredAt": "2026-01-01T00:00:00Z",
								    "type": "DEPOSIT",
								    "amount": 1000,
								    "currency": "RUB"
								  },
								  {
								    "sourceOperationId": "before-open",
								    "sourceOrder": 2,
								    "occurredAt": "2025-12-31T23:00:00Z",
								    "type": "DEPOSIT",
								    "amount": 1000,
								    "currency": "RUB"
								  }
								]
								""")))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.confirmable").value(false))
				.andExpect(jsonPath("$.items[0].status").value("INVALID"))
				.andExpect(jsonPath("$.items[0].errorCode").value("OPERATION_NOT_AFTER_OPENING_SNAPSHOT"))
				.andExpect(jsonPath("$.items[1].status").value("INVALID"))
				.andExpect(jsonPath("$.items[1].errorCode").value("OPERATION_NOT_AFTER_OPENING_SNAPSHOT"));
	}

	@Test
	void confirm_usesSnapshot_andPreservesMonetaryIdentity() throws Exception {
		String suffix = UUID.randomUUID().toString().substring(0, 8);
		UUID accountId = createAccount("Imp open conf " + suffix, "OTHER", "RUB");
		UUID instrumentId = createInstrument("IOC" + suffix, "Imp Open Conf", "STOCK", "RUB");

		JsonNode snapshot = putSnapshot(accountId, """
				{
				  "effectiveAt": "2026-01-01T00:00:00Z",
				  "source": "MANUAL",
				  "cashBalances": [{"currency":"RUB","amount":100000}],
				  "positions": [{"instrumentId":"%s","quantity":10,"valuationUnitPrice":1000}]
				}
				""".formatted(instrumentId));

		MvcResult preview = mockMvc.perform(post("/api/operation-imports/preview")
						.contentType(MediaType.APPLICATION_JSON)
						.content(previewJson(accountId, """
								[
								  {
								    "sourceOperationId": "conf-wd",
								    "sourceOrder": 1,
								    "occurredAt": "2026-01-05T09:00:00Z",
								    "type": "WITHDRAWAL",
								    "amount": 5000.55,
								    "currency": "RUB"
								  },
								  {
								    "sourceOperationId": "conf-sell",
								    "sourceOrder": 2,
								    "occurredAt": "2026-01-06T09:00:00Z",
								    "type": "SELL",
								    "instrumentId": "%s",
								    "quantity": 2,
								    "unitPrice": 1100.25,
								    "fee": 1.10,
								    "currency": "RUB"
								  }
								]
								""".formatted(instrumentId))))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.confirmable").value(true))
				.andExpect(jsonPath("$.openingSnapshotId").value(snapshot.get("id").asText()))
				.andReturn();

		UUID batchId = UUID.fromString(
				objectMapper.readTree(preview.getResponse().getContentAsString()).get("id").asText()
		);
		long before = operationRepository.countByAccountId(accountId);

		mockMvc.perform(post("/api/operation-imports/{id}/confirm", batchId))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("CONFIRMED"))
				.andExpect(jsonPath("$.importedItems").value(2))
				.andExpect(jsonPath("$.openingSnapshotId").value(snapshot.get("id").asText()));

		assertThat(operationRepository.countByAccountId(accountId)).isEqualTo(before + 2);
		var ops = operationRepository.findAllByAccountIdOrdered(accountId);
		var wd = ops.stream().filter(o -> "conf-wd".equals(o.getExternalId())).findFirst().orElseThrow();
		var sell = ops.stream().filter(o -> "conf-sell".equals(o.getExternalId())).findFirst().orElseThrow();
		assertThat(wd.getAmount()).isEqualByComparingTo("5000.55");
		assertThat(sell.getUnitPrice()).isEqualByComparingTo("1100.25");
		assertThat(sell.getFee()).isEqualByComparingTo("1.10");
		assertThat(sell.getQuantity()).isEqualByComparingTo("2");
	}

	@Test
	void changeSnapshotBetweenPreviewAndConfirm_revalidates_noPartialOps() throws Exception {
		String suffix = UUID.randomUUID().toString().substring(0, 8);
		UUID accountId = createAccount("Imp open race " + suffix, "OTHER", "RUB");
		UUID instrumentId = createInstrument("IOR" + suffix, "Imp Open Race", "STOCK", "RUB");

		putSnapshot(accountId, """
				{
				  "effectiveAt": "2026-01-01T00:00:00Z",
				  "source": "MANUAL",
				  "cashBalances": [{"currency":"RUB","amount":100}],
				  "positions": [{"instrumentId":"%s","quantity":10,"valuationUnitPrice":100}]
				}
				""".formatted(instrumentId));

		MvcResult preview = mockMvc.perform(post("/api/operation-imports/preview")
						.contentType(MediaType.APPLICATION_JSON)
						.content(previewJson(accountId, """
								[{
								  "sourceOperationId": "race-sell",
								  "sourceOrder": 1,
								  "occurredAt": "2026-01-10T09:00:00Z",
								  "type": "SELL",
								  "instrumentId": "%s",
								  "quantity": 8,
								  "unitPrice": 100,
								  "currency": "RUB"
								}]
								""".formatted(instrumentId))))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.confirmable").value(true))
				.andReturn();
		UUID batchId = UUID.fromString(
				objectMapper.readTree(preview.getResponse().getContentAsString()).get("id").asText()
		);
		long before = operationRepository.countByAccountId(accountId);

		// Shrink opening position so previewed SELL no longer fits.
		putSnapshot(accountId, """
				{
				  "effectiveAt": "2026-01-01T00:00:00Z",
				  "source": "MANUAL",
				  "cashBalances": [{"currency":"RUB","amount":100}],
				  "positions": [{"instrumentId":"%s","quantity":2,"valuationUnitPrice":100}]
				}
				""".formatted(instrumentId));

		mockMvc.perform(post("/api/operation-imports/{id}/confirm", batchId))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.confirmable").value(false))
				.andExpect(jsonPath("$.status").value("PREVIEWED"));

		assertThat(operationRepository.countByAccountId(accountId)).isEqualTo(before);
		assertThat(operationRepository.findAllByAccountIdOrdered(accountId))
				.noneMatch(o -> "race-sell".equals(o.getExternalId()));
	}

	@Test
	void confirm_doesNotCreatePartialOperations() throws Exception {
		String suffix = UUID.randomUUID().toString().substring(0, 8);
		UUID accountId = createAccount("Imp open partial " + suffix, "OTHER", "RUB");
		UUID instrumentId = createInstrument("IOP" + suffix, "Imp Open Partial", "STOCK", "RUB");

		putSnapshot(accountId, """
				{
				  "effectiveAt": "2026-01-01T00:00:00Z",
				  "source": "MANUAL",
				  "cashBalances": [{"currency":"RUB","amount":1000}],
				  "positions": [{"instrumentId":"%s","quantity":5,"valuationUnitPrice":100}]
				}
				""".formatted(instrumentId));

		// Batch mixes a valid withdrawal with a sell that exceeds opening qty — not confirmable.
		MvcResult preview = mockMvc.perform(post("/api/operation-imports/preview")
						.contentType(MediaType.APPLICATION_JSON)
						.content(previewJson(accountId, """
								[
								  {
								    "sourceOperationId": "partial-wd",
								    "sourceOrder": 1,
								    "occurredAt": "2026-01-10T09:00:00Z",
								    "type": "WITHDRAWAL",
								    "amount": 100,
								    "currency": "RUB"
								  },
								  {
								    "sourceOperationId": "partial-sell",
								    "sourceOrder": 2,
								    "occurredAt": "2026-01-11T09:00:00Z",
								    "type": "SELL",
								    "instrumentId": "%s",
								    "quantity": 20,
								    "unitPrice": 100,
								    "currency": "RUB"
								  }
								]
								""".formatted(instrumentId))))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.confirmable").value(false))
				.andExpect(jsonPath("$.items[1].errorCode").value("INSUFFICIENT_POSITION"))
				.andReturn();
		UUID batchId = UUID.fromString(
				objectMapper.readTree(preview.getResponse().getContentAsString()).get("id").asText()
		);
		long before = operationRepository.countByAccountId(accountId);

		mockMvc.perform(post("/api/operation-imports/{id}/confirm", batchId))
				.andExpect(status().isConflict());

		assertThat(operationRepository.countByAccountId(accountId)).isEqualTo(before);
		assertThat(operationRepository.findAllByAccountIdOrdered(accountId))
				.noneMatch(o -> "partial-wd".equals(o.getExternalId()) || "partial-sell".equals(o.getExternalId()));
	}

	private JsonNode putSnapshot(UUID accountId, String json) throws Exception {
		MvcResult result = mockMvc.perform(put("/api/accounts/{id}/opening-snapshot", accountId)
						.contentType(MediaType.APPLICATION_JSON)
						.content(json))
				.andExpect(status().isOk())
				.andReturn();
		return objectMapper.readTree(result.getResponse().getContentAsString());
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
				.andExpect(status().is2xxSuccessful())
				.andReturn();
		return UUID.fromString(objectMapper.readTree(result.getResponse().getContentAsString()).get("id").asText());
	}

	private UUID createInstrument(String ticker, String name, String type, String currency) throws Exception {
		MvcResult result = mockMvc.perform(post("/api/instruments")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"ticker":"%s","name":"%s","type":"%s","currency":"%s"}
								""".formatted(ticker, name, type, currency)))
				.andExpect(status().is2xxSuccessful())
				.andReturn();
		return UUID.fromString(objectMapper.readTree(result.getResponse().getContentAsString()).get("id").asText());
	}
}
