package com.evinfraspace.CapitalTracker.operationimport;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrlPattern;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import com.evinfraspace.CapitalTracker.common.error.DomainException;
import com.evinfraspace.CapitalTracker.operation.OperationSource;
import com.evinfraspace.CapitalTracker.operation.PortfolioOperationRepository;
import com.evinfraspace.CapitalTracker.operationimport.dto.ImportBatchResponse;
import com.evinfraspace.CapitalTracker.portfolio.OpeningPortfolioState;
import com.evinfraspace.CapitalTracker.support.PostgresTestcontainersConfiguration;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@SpringBootTest
@Import(PostgresTestcontainersConfiguration.class)
class OperationImportIntegrationTest {

	@Autowired
	private WebApplicationContext webApplicationContext;

	@Autowired
	private ObjectMapper objectMapper;

	@Autowired
	private OperationImportService importService;

	@Autowired
	private PortfolioOperationRepository operationRepository;

	@Autowired
	private com.evinfraspace.CapitalTracker.portfolio.PortfolioTimelineValidator timelineValidator;

	@Autowired
	private org.springframework.jdbc.core.JdbcTemplate jdbcTemplate;

	private MockMvc mockMvc;

	@BeforeEach
	void setUp() {
		mockMvc = MockMvcBuilders.webAppContextSetup(webApplicationContext).build();
	}

	@Test
	void previewValidBatch_createsSessionWithoutPortfolioOperations() throws Exception {
		UUID accountId = createAccount("Import preview", "OTHER", "RUB");
		long before = operationRepository.countByAccountId(accountId);

		MvcResult result = mockMvc.perform(post("/api/operation-imports/preview")
						.contentType(MediaType.APPLICATION_JSON)
						.content(previewJson(accountId, null, """
								[
								  {
								    "sourceOperationId": "demo-001",
								    "sourceOrder": 1,
								    "occurredAt": "2026-01-01T09:00:00Z",
								    "type": "DEPOSIT",
								    "amount": 100000.00,
								    "currency": "RUB",
								    "rawPayload": "{\\"line\\":1}"
								  }
								]
								""")))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("PREVIEWED"))
				.andExpect(jsonPath("$.newItems").value(1))
				.andExpect(jsonPath("$.confirmable").value(true))
				.andExpect(jsonPath("$.items[0].status").value("NEW"))
				.andExpect(jsonPath("$.items[0].rawPayload").doesNotExist())
				.andReturn();

		JsonNode body = objectMapper.readTree(result.getResponse().getContentAsString());
		UUID batchId = UUID.fromString(body.get("id").asText());
		assertThat(operationRepository.countByAccountId(accountId)).isEqualTo(before);

		ImportBatchResponse stored = importService.getById(batchId);
		assertThat(stored.items().getFirst().errorCode()).isNull();
		assertThat(importService.getById(batchId).items()).hasSize(1);
	}

	@Test
	void preview_detectsInBatchAndExistingDuplicates() throws Exception {
		UUID accountId = createAccount("Import dups", "OTHER", "RUB");
		MvcResult seed = mockMvc.perform(post("/api/operation-imports/preview")
						.contentType(MediaType.APPLICATION_JSON)
						.content(previewJson(accountId, null, """
								[{
								  "sourceOperationId": "exist-001",
								  "sourceOrder": 1,
								  "occurredAt": "2026-01-01T09:00:00Z",
								  "type": "DEPOSIT",
								  "amount": 50000,
								  "currency": "RUB"
								}]
								""")))
				.andExpect(status().isOk())
				.andReturn();
		UUID seedBatch = UUID.fromString(objectMapper.readTree(seed.getResponse().getContentAsString()).get("id").asText());
		mockMvc.perform(post("/api/operation-imports/{id}/confirm", seedBatch))
				.andExpect(status().isOk());

		mockMvc.perform(post("/api/operation-imports/preview")
						.contentType(MediaType.APPLICATION_JSON)
						.content(previewJson(accountId, null, """
								[
								  {
								    "sourceOperationId": "dup-in-batch",
								    "sourceOrder": 1,
								    "occurredAt": "2026-01-02T09:00:00Z",
								    "type": "DEPOSIT",
								    "amount": 1000,
								    "currency": "RUB"
								  },
								  {
								    "sourceOperationId": "dup-in-batch",
								    "sourceOrder": 2,
								    "occurredAt": "2026-01-02T10:00:00Z",
								    "type": "DEPOSIT",
								    "amount": 2000,
								    "currency": "RUB"
								  },
								  {
								    "sourceOperationId": "exist-001",
								    "sourceOrder": 3,
								    "occurredAt": "2026-01-01T09:00:00Z",
								    "type": "DEPOSIT",
								    "amount": 50000,
								    "currency": "RUB"
								  }
								]
								""")))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.items[0].status").value("NEW"))
				.andExpect(jsonPath("$.items[1].status").value("INVALID"))
				.andExpect(jsonPath("$.items[1].errorCode").value("DUPLICATE_SOURCE_OPERATION_ID"))
				.andExpect(jsonPath("$.items[2].status").value("DUPLICATE"))
				.andExpect(jsonPath("$.items[2].errorCode").value("DUPLICATE_EXISTING_OPERATION"))
				.andExpect(jsonPath("$.confirmable").value(true));
	}

	@Test
	void preview_unknownInstrumentInvalidCurrencyAndInvalidOperation() throws Exception {
		UUID accountId = createAccount("Import invalids", "OTHER", "RUB");
		UUID knownInstrument = createInstrument("BAD", "Bad Helper", "STOCK", "RUB");

		mockMvc.perform(post("/api/operation-imports/preview")
						.contentType(MediaType.APPLICATION_JSON)
						.content(previewJson(accountId, null, """
								[
								  {
								    "sourceOperationId": "bad-instrument",
								    "sourceOrder": 1,
								    "occurredAt": "2026-01-01T09:00:00Z",
								    "type": "BUY",
								    "instrumentId": "%s",
								    "quantity": 1,
								    "unitPrice": 10,
								    "currency": "RUB"
								  },
								  {
								    "sourceOperationId": "bad-currency",
								    "sourceOrder": 2,
								    "occurredAt": "2026-01-01T10:00:00Z",
								    "type": "BUY",
								    "instrumentId": "%s",
								    "quantity": 1,
								    "unitPrice": 10,
								    "currency": "USD"
								  },
								  {
								    "sourceOperationId": "bad-op",
								    "sourceOrder": 3,
								    "occurredAt": "2026-01-01T11:00:00Z",
								    "type": "BUY",
								    "instrumentId": "%s",
								    "currency": "RUB"
								  }
								]
								""".formatted(UUID.randomUUID(), knownInstrument, knownInstrument))))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.items[0].errorCode").value("UNKNOWN_INSTRUMENT"))
				.andExpect(jsonPath("$.items[1].errorCode").value("OPERATION_INSTRUMENT_CURRENCY_MISMATCH"))
				.andExpect(jsonPath("$.items[2].errorCode").value("INVALID_OPERATION"));
	}

	@Test
	void preview_rejectsBatchOverLimitAndInvalidJson() throws Exception {
		UUID accountId = createAccount("Import limit", "OTHER", "RUB");
		StringBuilder ops = new StringBuilder("[");
		for (int i = 0; i < 5001; i++) {
			if (i > 0) {
				ops.append(',');
			}
			ops.append("""
					{"sourceOperationId":"x-%d","sourceOrder":%d,"occurredAt":"2026-01-01T09:00:00Z","type":"DEPOSIT","amount":1,"currency":"RUB"}
					""".formatted(i, i));
		}
		ops.append(']');

		mockMvc.perform(post("/api/operation-imports/preview")
						.contentType(MediaType.APPLICATION_JSON)
						.content(previewJson(accountId, null, ops.toString())))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("IMPORT_BATCH_TOO_LARGE"));

		mockMvc.perform(post("/api/operation-imports/preview")
						.contentType(MediaType.APPLICATION_JSON)
						.content("{not-json"))
				.andExpect(status().isBadRequest());
	}

	@Test
	void confirm_savesNewSkipsDuplicatesAndIsIdempotent() throws Exception {
		UUID accountId = createAccount("Import confirm", "OTHER", "RUB");
		UUID instrumentId = createInstrument("IMP", "Import Stock", "STOCK", "RUB");

		String batchBody = previewJson(accountId, instrumentId, """
				[
				  {
				    "sourceOperationId": "c-dep",
				    "sourceOrder": 1,
				    "occurredAt": "2026-01-01T09:00:00Z",
				    "type": "DEPOSIT",
				    "amount": 100000,
				    "currency": "RUB"
				  },
				  {
				    "sourceOperationId": "c-buy",
				    "sourceOrder": 2,
				    "occurredAt": "2026-01-02T09:00:00Z",
				    "type": "BUY",
				    "instrumentId": "%s",
				    "quantity": 10,
				    "unitPrice": 1000,
				    "fee": 0,
				    "currency": "RUB"
				  }
				]
				""".formatted(instrumentId));

		MvcResult preview = mockMvc.perform(post("/api/operation-imports/preview")
						.contentType(MediaType.APPLICATION_JSON)
						.content(batchBody))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.newItems").value(2))
				.andReturn();
		UUID batchId = UUID.fromString(objectMapper.readTree(preview.getResponse().getContentAsString()).get("id").asText());

		mockMvc.perform(post("/api/operation-imports/{id}/confirm", batchId))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("CONFIRMED"))
				.andExpect(jsonPath("$.importedItems").value(2));

		assertThat(operationRepository.countByAccountId(accountId)).isEqualTo(2);

		mockMvc.perform(post("/api/market-prices")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "instrumentId": "%s",
								  "priceDate": "2026-01-02",
								  "price": 1000,
								  "currency": "RUB",
								  "source": "MANUAL"
								}
								""".formatted(instrumentId)))
				.andExpect(status().is2xxSuccessful());

		mockMvc.perform(get("/api/portfolio/value").param("accountId", accountId.toString()).param("date", "2026-01-02"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.cashBalance").value(90000.0));

		// repeat preview → duplicates
		MvcResult preview2 = mockMvc.perform(post("/api/operation-imports/preview")
						.contentType(MediaType.APPLICATION_JSON)
						.content(batchBody))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.duplicateItems").value(2))
				.andExpect(jsonPath("$.newItems").value(0))
				.andExpect(jsonPath("$.confirmable").value(true))
				.andReturn();
		UUID batch2 = UUID.fromString(objectMapper.readTree(preview2.getResponse().getContentAsString()).get("id").asText());

		mockMvc.perform(post("/api/operation-imports/{id}/confirm", batch2))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("CONFIRMED"))
				.andExpect(jsonPath("$.importedItems").value(0))
				.andExpect(jsonPath("$.skippedDuplicates").value(2));

		assertThat(operationRepository.countByAccountId(accountId)).isEqualTo(2);

		mockMvc.perform(post("/api/operation-imports/{id}/confirm", batchId))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("CONFIRMED"))
				.andExpect(jsonPath("$.importedItems").value(2));
		assertThat(operationRepository.countByAccountId(accountId)).isEqualTo(2);
	}

	@Test
	void confirm_newPlusDuplicate_savesOnlyNew() throws Exception {
		UUID accountId = createAccount("Import mix", "OTHER", "RUB");
		MvcResult seed = mockMvc.perform(post("/api/operation-imports/preview")
						.contentType(MediaType.APPLICATION_JSON)
						.content(previewJson(accountId, null, """
								[{
								  "sourceOperationId": "keep-dep",
								  "sourceOrder": 1,
								  "occurredAt": "2026-01-01T09:00:00Z",
								  "type": "DEPOSIT",
								  "amount": 100000,
								  "currency": "RUB"
								}]
								""")))
				.andExpect(status().isOk())
				.andReturn();
		mockMvc.perform(post("/api/operation-imports/{id}/confirm",
						UUID.fromString(objectMapper.readTree(seed.getResponse().getContentAsString()).get("id").asText())))
				.andExpect(status().isOk());

		MvcResult preview = mockMvc.perform(post("/api/operation-imports/preview")
						.contentType(MediaType.APPLICATION_JSON)
						.content(previewJson(accountId, null, """
								[
								  {
								    "sourceOperationId": "keep-dep",
								    "sourceOrder": 1,
								    "occurredAt": "2026-01-01T09:00:00Z",
								    "type": "DEPOSIT",
								    "amount": 100000,
								    "currency": "RUB"
								  },
								  {
								    "sourceOperationId": "extra-dep",
								    "sourceOrder": 2,
								    "occurredAt": "2026-01-02T09:00:00Z",
								    "type": "DEPOSIT",
								    "amount": 1000,
								    "currency": "RUB"
								  }
								]
								""")))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.newItems").value(1))
				.andExpect(jsonPath("$.duplicateItems").value(1))
				.andReturn();
		UUID batchId = UUID.fromString(objectMapper.readTree(preview.getResponse().getContentAsString()).get("id").asText());

		mockMvc.perform(post("/api/operation-imports/{id}/confirm", batchId))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.importedItems").value(1));
		assertThat(operationRepository.countByAccountId(accountId)).isEqualTo(2);
	}

	@Test
	void confirm_blocksOnInvalidTimelineCashAndPosition() throws Exception {
		UUID accountId = createAccount("Import conflict", "OTHER", "RUB");
		UUID instrumentId = createInstrument("BLK", "Block Stock", "STOCK", "RUB");

		// insufficient cash in package
		MvcResult cashPreview = mockMvc.perform(post("/api/operation-imports/preview")
						.contentType(MediaType.APPLICATION_JSON)
						.content(previewJson(accountId, instrumentId, """
								[
								  {
								    "sourceOperationId": "cash-buy",
								    "sourceOrder": 1,
								    "occurredAt": "2026-02-01T09:00:00Z",
								    "type": "BUY",
								    "instrumentId": "%s",
								    "quantity": 10,
								    "unitPrice": 1000,
								    "currency": "RUB"
								  }
								]
								""".formatted(instrumentId))))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.confirmable").value(false))
				.andExpect(jsonPath("$.items[0].errorCode").value("INSUFFICIENT_CASH"))
				.andReturn();
		UUID cashBatch = UUID.fromString(objectMapper.readTree(cashPreview.getResponse().getContentAsString()).get("id").asText());
		long before = operationRepository.countByAccountId(accountId);
		mockMvc.perform(post("/api/operation-imports/{id}/confirm", cashBatch))
				.andExpect(status().isConflict());
		assertThat(operationRepository.countByAccountId(accountId)).isEqualTo(before);

		// seed portfolio then sell too much
		createManualOperation(accountId, "2026-03-01T09:00:00Z", "DEPOSIT", 10000, "pos-dep");
		mockMvc.perform(post("/api/operations")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "accountId": "%s",
								  "instrumentId": "%s",
								  "occurredAt": "2026-03-01T10:00:00Z",
								  "type": "BUY",
								  "quantity": 5,
								  "unitPrice": 100,
								  "currency": "RUB",
								  "externalId": "pos-buy",
								  "source": "MANUAL"
								}
								""".formatted(accountId, instrumentId)))
				.andExpect(status().isCreated());

		MvcResult posPreview = mockMvc.perform(post("/api/operation-imports/preview")
						.contentType(MediaType.APPLICATION_JSON)
						.content(previewJson(accountId, instrumentId, """
								[
								  {
								    "sourceOperationId": "pos-sell",
								    "sourceOrder": 1,
								    "occurredAt": "2026-03-02T09:00:00Z",
								    "type": "SELL",
								    "instrumentId": "%s",
								    "quantity": 10,
								    "unitPrice": 100,
								    "currency": "RUB"
								  }
								]
								""".formatted(instrumentId))))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.items[0].errorCode").value("INSUFFICIENT_POSITION"))
				.andReturn();
		UUID posBatch = UUID.fromString(objectMapper.readTree(posPreview.getResponse().getContentAsString()).get("id").asText());
		long beforeSell = operationRepository.countByAccountId(accountId);
		mockMvc.perform(post("/api/operation-imports/{id}/confirm", posBatch))
				.andExpect(status().isConflict());
		assertThat(operationRepository.countByAccountId(accountId)).isEqualTo(beforeSell);
	}

	@Test
	void confirm_blocksWhenHistoricalImportBreaksFutureOperation() throws Exception {
		UUID accountId = createAccount("Import history break", "OTHER", "RUB");
		UUID instrumentId = createInstrument("BRK", "Break Stock", "STOCK", "RUB");
		createManualOperation(accountId, "2026-04-01T09:00:00Z", "DEPOSIT", 10000, "hist-dep");
		createManualOperation(accountId, "2026-04-20T09:00:00Z", "WITHDRAWAL", 9000, "hist-wd");

		MvcResult preview = mockMvc.perform(post("/api/operation-imports/preview")
						.contentType(MediaType.APPLICATION_JSON)
						.content(previewJson(accountId, instrumentId, """
								[
								  {
								    "sourceOperationId": "hist-buy-breaker",
								    "sourceOrder": 1,
								    "occurredAt": "2026-04-10T09:00:00Z",
								    "type": "BUY",
								    "instrumentId": "%s",
								    "quantity": 5,
								    "unitPrice": 1000,
								    "currency": "RUB"
								  }
								]
								""".formatted(instrumentId))))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.confirmable").value(false))
				.andExpect(jsonPath("$.items[0].errorCode").value("TIMELINE_VIOLATION"))
				.andReturn();
		UUID batchId = UUID.fromString(objectMapper.readTree(preview.getResponse().getContentAsString()).get("id").asText());
		assertThat(operationRepository.countByAccountId(accountId)).isEqualTo(2);
		mockMvc.perform(post("/api/operation-imports/{id}/confirm", batchId))
				.andExpect(status().isConflict());
		assertThat(operationRepository.countByAccountId(accountId)).isEqualTo(2);
	}

	@Test
	void confirm_revalidatesWhenPortfolioChangedBetweenPreviewAndConfirm() throws Exception {
		UUID accountId = createAccount("Import race", "OTHER", "RUB");
		UUID instrumentId = createInstrument("RACE", "Race Stock", "STOCK", "RUB");

		MvcResult preview = mockMvc.perform(post("/api/operation-imports/preview")
						.contentType(MediaType.APPLICATION_JSON)
						.content(previewJson(accountId, instrumentId, """
								[
								  {
								    "sourceOperationId": "race-buy",
								    "sourceOrder": 1,
								    "occurredAt": "2026-05-02T09:00:00Z",
								    "type": "BUY",
								    "instrumentId": "%s",
								    "quantity": 10,
								    "unitPrice": 100,
								    "currency": "RUB"
								  }
								]
								""".formatted(instrumentId))))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.confirmable").value(false))
				.andExpect(jsonPath("$.items[0].errorCode").value("INSUFFICIENT_CASH"))
				.andReturn();
		UUID batchId = UUID.fromString(objectMapper.readTree(preview.getResponse().getContentAsString()).get("id").asText());

		createManualOperation(accountId, "2026-05-01T09:00:00Z", "DEPOSIT", 50000, "race-dep");

		mockMvc.perform(post("/api/operation-imports/{id}/confirm", batchId))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("CONFIRMED"))
				.andExpect(jsonPath("$.importedItems").value(1));
		assertThat(operationRepository.countByAccountId(accountId)).isEqualTo(2);
	}

	@Test
	void sourceOrder_isDeterministicForSameOccurredAt() throws Exception {
		UUID accountId = createAccount("Import order", "OTHER", "RUB");
		MvcResult preview = mockMvc.perform(post("/api/operation-imports/preview")
						.contentType(MediaType.APPLICATION_JSON)
						.content(previewJson(accountId, null, """
								[
								  {
								    "sourceOperationId": "ord-b",
								    "sourceOrder": 2,
								    "occurredAt": "2026-06-01T09:00:00Z",
								    "type": "WITHDRAWAL",
								    "amount": 40,
								    "currency": "RUB"
								  },
								  {
								    "sourceOperationId": "ord-a",
								    "sourceOrder": 1,
								    "occurredAt": "2026-06-01T09:00:00Z",
								    "type": "DEPOSIT",
								    "amount": 100,
								    "currency": "RUB"
								  }
								]
								""")))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.confirmable").value(true))
				.andReturn();
		UUID batchId = UUID.fromString(objectMapper.readTree(preview.getResponse().getContentAsString()).get("id").asText());
		mockMvc.perform(post("/api/operation-imports/{id}/confirm", batchId))
				.andExpect(status().isOk());

		var ops = operationRepository.findAllByAccountIdOrdered(accountId);
		assertThat(ops).hasSize(2);
		assertThat(ops.get(0).getExternalId()).isEqualTo("ord-a");
		assertThat(ops.get(1).getExternalId()).isEqualTo("ord-b");
		assertThat(ops.get(0).getSourceOrder()).isEqualTo(1);
		assertThat(ops.get(1).getSourceOrder()).isEqualTo(2);
	}

	@Test
	void searchDesc_reversesTimelineTieBreakersForSameOccurredAt() throws Exception {
		UUID accountId = createAccount("Import search tie", "OTHER", "RUB");
		String at = "2026-06-15T12:00:00Z";

		MvcResult preview = mockMvc.perform(post("/api/operation-imports/preview")
						.contentType(MediaType.APPLICATION_JSON)
						.content(previewJson(accountId, null, """
								[
								  {
								    "sourceOperationId": "tie-1",
								    "sourceOrder": 1,
								    "occurredAt": "%s",
								    "type": "DEPOSIT",
								    "amount": 20,
								    "currency": "RUB"
								  },
								  {
								    "sourceOperationId": "tie-0",
								    "sourceOrder": 0,
								    "occurredAt": "%s",
								    "type": "DEPOSIT",
								    "amount": 10,
								    "currency": "RUB"
								  }
								]
								""".formatted(at, at))))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.confirmable").value(true))
				.andReturn();
		UUID batchId = UUID.fromString(objectMapper.readTree(preview.getResponse().getContentAsString()).get("id").asText());
		mockMvc.perform(post("/api/operation-imports/{id}/confirm", batchId))
				.andExpect(status().isOk());

		createManualOperation(accountId, at, "DEPOSIT", 30, "tie-null");

		var timelineAsc = operationRepository.findAllByAccountIdOrdered(accountId);
		assertThat(timelineAsc).hasSize(3);
		assertThat(timelineAsc.get(0).getExternalId()).isEqualTo("tie-0");
		assertThat(timelineAsc.get(0).getSourceOrder()).isEqualTo(0);
		assertThat(timelineAsc.get(1).getExternalId()).isEqualTo("tie-1");
		assertThat(timelineAsc.get(1).getSourceOrder()).isEqualTo(1);
		assertThat(timelineAsc.get(2).getExternalId()).isEqualTo("tie-null");
		assertThat(timelineAsc.get(2).getSourceOrder()).isNull();

		MvcResult list = mockMvc.perform(get("/api/operations")
						.param("accountId", accountId.toString()))
				.andExpect(status().isOk())
				.andReturn();
		JsonNode ops = objectMapper.readTree(list.getResponse().getContentAsString());
		assertThat(ops).hasSize(3);
		assertThat(ops.get(0).get("externalId").asText()).isEqualTo("tie-null");
		assertThat(ops.get(1).get("externalId").asText()).isEqualTo("tie-1");
		assertThat(ops.get(2).get("externalId").asText()).isEqualTo("tie-0");
	}

	@Test
	void concurrentConfirm_doesNotDoublePersist() throws Exception {
		UUID accountId = createAccount("Import concurrent", "OTHER", "RUB");
		MvcResult preview = mockMvc.perform(post("/api/operation-imports/preview")
						.contentType(MediaType.APPLICATION_JSON)
						.content(previewJson(accountId, null, """
								[
								  {
								    "sourceOperationId": "conc-1",
								    "sourceOrder": 1,
								    "occurredAt": "2026-07-01T09:00:00Z",
								    "type": "DEPOSIT",
								    "amount": 25000,
								    "currency": "RUB"
								  }
								]
								""")))
				.andExpect(status().isOk())
				.andReturn();
		UUID batchId = UUID.fromString(objectMapper.readTree(preview.getResponse().getContentAsString()).get("id").asText());

		ExecutorService pool = Executors.newFixedThreadPool(2);
		CountDownLatch start = new CountDownLatch(1);
		AtomicInteger confirmed = new AtomicInteger();
		List<Future<?>> futures = new ArrayList<>();
		for (int i = 0; i < 2; i++) {
			futures.add(pool.submit(() -> {
				start.await(5, TimeUnit.SECONDS);
				ImportBatchResponse response = importService.confirm(batchId);
				if (response.status() == ImportBatchStatus.CONFIRMED) {
					confirmed.incrementAndGet();
				}
				return null;
			}));
		}
		start.countDown();
		for (Future<?> future : futures) {
			future.get(30, TimeUnit.SECONDS);
		}
		pool.shutdownNow();

		assertThat(confirmed.get()).isEqualTo(2);
		assertThat(operationRepository.countByAccountId(accountId)).isEqualTo(1);
	}

	@Test
	void ui_importsPageUploadPreviewAndConfirm() throws Exception {
		UUID accountId = createAccount("Import UI", "OTHER", "RUB");
		UUID instrumentId = createInstrument("UIX", "UI Stock", "STOCK", "RUB");

		mockMvc.perform(get("/imports"))
				.andExpect(status().isOk())
				.andExpect(view().name("imports"))
				.andExpect(content().string(org.hamcrest.Matchers.containsString("Импорт операций")));

		String json = """
				{
				  "operations": [
				    {
				      "sourceOperationId": "ui-dep",
				      "sourceOrder": 1,
				      "occurredAt": "2026-08-01T09:00:00Z",
				      "type": "DEPOSIT",
				      "amount": 100000,
				      "currency": "RUB"
				    },
				    {
				      "sourceOperationId": "ui-buy",
				      "sourceOrder": 2,
				      "occurredAt": "2026-08-02T09:00:00Z",
				      "type": "BUY",
				      "instrumentId": "%s",
				      "quantity": 10,
				      "unitPrice": 1000,
				      "fee": 0,
				      "currency": "RUB"
				    }
				  ]
				}
				""".formatted(instrumentId);
		MockMultipartFile file = new MockMultipartFile(
				"file",
				"sample.json",
				"application/json",
				json.getBytes(StandardCharsets.UTF_8)
		);

		MvcResult upload = mockMvc.perform(multipart("/imports/preview")
						.file(file)
						.param("accountId", accountId.toString())
						.param("source", "GENERIC_JSON"))
				.andExpect(status().is3xxRedirection())
				.andExpect(redirectedUrlPattern("/imports?**"))
				.andReturn();

		String redirected = upload.getResponse().getRedirectedUrl();
		assertThat(redirected).contains("batchId=");
		UUID batchId = UUID.fromString(redirected.replaceAll(".*batchId=([^&]+).*", "$1"));

		mockMvc.perform(get("/imports").param("batchId", batchId.toString()).param("accountId", accountId.toString()))
				.andExpect(status().isOk())
				.andExpect(model().attributeExists("preview"))
				.andExpect(content().string(org.hamcrest.Matchers.containsString("UIX")))
				.andExpect(content().string(org.hamcrest.Matchers.containsString("NEW")));

		mockMvc.perform(post("/imports/confirm")
						.param("batchId", batchId.toString())
						.param("accountId", accountId.toString()))
				.andExpect(status().is3xxRedirection());

		mockMvc.perform(get("/imports").param("batchId", batchId.toString()))
				.andExpect(status().isOk())
				.andExpect(content().string(org.hamcrest.Matchers.containsString("CONFIRMED")))
				.andExpect(content().string(org.hamcrest.Matchers.containsString("Сохранено")));
	}

	@Test
	void listAndGetEndpoints_work() throws Exception {
		UUID accountId = createAccount("Import list", "OTHER", "RUB");
		MvcResult preview = mockMvc.perform(post("/api/operation-imports/preview")
						.contentType(MediaType.APPLICATION_JSON)
						.content(previewJson(accountId, null, """
								[{
								  "sourceOperationId": "list-1",
								  "sourceOrder": 0,
								  "occurredAt": "2026-09-01T09:00:00Z",
								  "type": "DEPOSIT",
								  "amount": 10,
								  "currency": "RUB"
								}]
								""")))
				.andExpect(status().isOk())
				.andReturn();
		UUID batchId = UUID.fromString(objectMapper.readTree(preview.getResponse().getContentAsString()).get("id").asText());

		mockMvc.perform(get("/api/operation-imports").param("accountId", accountId.toString()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.content[0].batchId").value(batchId.toString()))
				.andExpect(jsonPath("$.content[0].items").doesNotExist())
				.andExpect(jsonPath("$.content[0].accountName").value("Import list"))
				.andExpect(jsonPath("$.size").value(20));

		mockMvc.perform(get("/api/operation-imports/{id}", batchId))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.id").value(batchId.toString()))
				.andExpect(jsonPath("$.items").isArray())
				.andExpect(jsonPath("$.items[0].sourceOperationId").value("list-1"));
	}

	@Test
	void externalId_tieBreaksSameOccurredAtAndSourceOrder_depositBeforeWithdrawal() throws Exception {
		UUID accountId = createAccount("Import tie ok", "OTHER", "RUB");
		String ops = """
				[
				  {
				    "sourceOperationId": "z-withdrawal",
				    "sourceOrder": 1,
				    "occurredAt": "2026-11-01T09:00:00Z",
				    "type": "WITHDRAWAL",
				    "amount": 100,
				    "currency": "RUB"
				  },
				  {
				    "sourceOperationId": "a-deposit",
				    "sourceOrder": 1,
				    "occurredAt": "2026-11-01T09:00:00Z",
				    "type": "DEPOSIT",
				    "amount": 100,
				    "currency": "RUB"
				  }
				]
				""";
		MvcResult preview = mockMvc.perform(post("/api/operation-imports/preview")
						.contentType(MediaType.APPLICATION_JSON)
						.content(previewJson(accountId, null, ops)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.confirmable").value(true))
				.andReturn();
		UUID batchId = UUID.fromString(objectMapper.readTree(preview.getResponse().getContentAsString()).get("id").asText());

		mockMvc.perform(post("/api/operation-imports/{id}/confirm", batchId))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("CONFIRMED"));

		var opsLoaded = operationRepository.findAllByAccountIdOrdered(accountId);
		assertThat(opsLoaded).extracting(o -> o.getExternalId())
				.containsExactly("a-deposit", "z-withdrawal");
		assertThat(timelineValidator.findFirstFailure(OpeningPortfolioState.empty(), opsLoaded)).isNull();
		assertThat(opsLoaded.stream()
				.map(o -> com.evinfraspace.CapitalTracker.portfolio.CashFlowRules.cashDelta(o))
				.reduce(java.math.BigDecimal.ZERO, java.math.BigDecimal::add))
				.isEqualByComparingTo("0.00");
	}

	@Test
	void externalId_tieBreaksSameOccurredAtAndSourceOrder_withdrawalBeforeDeposit_skipsConflict() throws Exception {
		UUID accountId = createAccount("Import tie fail", "OTHER", "RUB");
		String ops = """
				[
				  {
				    "sourceOperationId": "a-withdrawal",
				    "sourceOrder": 1,
				    "occurredAt": "2026-11-02T09:00:00Z",
				    "type": "WITHDRAWAL",
				    "amount": 100,
				    "currency": "RUB"
				  },
				  {
				    "sourceOperationId": "z-deposit",
				    "sourceOrder": 1,
				    "occurredAt": "2026-11-02T09:00:00Z",
				    "type": "DEPOSIT",
				    "amount": 100,
				    "currency": "RUB"
				  }
				]
				""";
		MvcResult preview = mockMvc.perform(post("/api/operation-imports/preview")
						.contentType(MediaType.APPLICATION_JSON)
						.content(previewJson(accountId, null, ops)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.confirmable").value(true))
				.andExpect(jsonPath("$.items[?(@.sourceOperationId=='a-withdrawal')].errorCode")
						.value(org.hamcrest.Matchers.hasItem("INSUFFICIENT_CASH")))
				.andExpect(jsonPath("$.items[?(@.sourceOperationId=='z-deposit')].status")
						.value(org.hamcrest.Matchers.hasItem("NEW")))
				.andReturn();
		UUID batchId = UUID.fromString(objectMapper.readTree(preview.getResponse().getContentAsString()).get("id").asText());
		mockMvc.perform(post("/api/operation-imports/{id}/confirm", batchId))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("CONFIRMED"));
		assertThat(operationRepository.findAllByAccountIdOrdered(accountId))
				.extracting(o -> o.getExternalId())
				.containsExactly("z-deposit");
	}

	@Test
	void reloadedTimeline_matchesPreviewAfterConfirm() throws Exception {
		UUID accountId = createAccount("Import reload", "OTHER", "RUB");
		MvcResult preview = mockMvc.perform(post("/api/operation-imports/preview")
						.contentType(MediaType.APPLICATION_JSON)
						.content(previewJson(accountId, null, """
								[
								  {
								    "sourceOperationId": "reload-wd",
								    "sourceOrder": 5,
								    "occurredAt": "2026-11-03T09:00:00Z",
								    "type": "WITHDRAWAL",
								    "amount": 30,
								    "currency": "RUB"
								  },
								  {
								    "sourceOperationId": "reload-dep",
								    "sourceOrder": 5,
								    "occurredAt": "2026-11-03T09:00:00Z",
								    "type": "DEPOSIT",
								    "amount": 30,
								    "currency": "RUB"
								  }
								]
								""")))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.confirmable").value(true))
				.andReturn();
		UUID batchId = UUID.fromString(objectMapper.readTree(preview.getResponse().getContentAsString()).get("id").asText());
		mockMvc.perform(post("/api/operation-imports/{id}/confirm", batchId))
				.andExpect(status().isOk());

		var reloaded = operationRepository.findAllByAccountIdOrdered(accountId);
		assertThat(reloaded).extracting(o -> o.getExternalId())
				.containsExactly("reload-dep", "reload-wd");
		assertThat(timelineValidator.findFirstFailure(OpeningPortfolioState.empty(), reloaded)).isNull();
	}

	@Test
	void previewOrder_independentOfInputSequence() throws Exception {
		UUID accountId = createAccount("Import sequence", "OTHER", "RUB");
		String forward = """
				[
				  {"sourceOperationId":"seq-a","sourceOrder":1,"occurredAt":"2026-11-04T09:00:00Z","type":"DEPOSIT","amount":50,"currency":"RUB"},
				  {"sourceOperationId":"seq-b","sourceOrder":1,"occurredAt":"2026-11-04T09:00:00Z","type":"WITHDRAWAL","amount":50,"currency":"RUB"}
				]
				""";
		String reverse = """
				[
				  {"sourceOperationId":"seq-b","sourceOrder":1,"occurredAt":"2026-11-04T09:00:00Z","type":"WITHDRAWAL","amount":50,"currency":"RUB"},
				  {"sourceOperationId":"seq-a","sourceOrder":1,"occurredAt":"2026-11-04T09:00:00Z","type":"DEPOSIT","amount":50,"currency":"RUB"}
				]
				""";
		MvcResult p1 = mockMvc.perform(post("/api/operation-imports/preview")
						.contentType(MediaType.APPLICATION_JSON)
						.content(previewJson(accountId, null, forward)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.confirmable").value(true))
				.andReturn();
		MvcResult p2 = mockMvc.perform(post("/api/operation-imports/preview")
						.contentType(MediaType.APPLICATION_JSON)
						.content(previewJson(accountId, null, reverse)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.confirmable").value(true))
				.andReturn();
		JsonNode b1 = objectMapper.readTree(p1.getResponse().getContentAsString());
		JsonNode b2 = objectMapper.readTree(p2.getResponse().getContentAsString());
		assertThat(b1.get("confirmable").asBoolean()).isEqualTo(b2.get("confirmable").asBoolean());
		assertThat(b1.get("newItems").asInt()).isEqualTo(b2.get("newItems").asInt());
		assertThat(b1.get("conflictItems").asInt()).isEqualTo(b2.get("conflictItems").asInt());
	}

	@Test
	void genericJson_cannotSpoofBrokerSource() throws Exception {
		UUID accountId = createAccount("Import source guard", "OTHER", "RUB");
		for (String spoofed : List.of("T_INVESTMENTS", "SBER_INVESTMENTS")) {
			MvcResult result = mockMvc.perform(post("/api/operation-imports/preview")
							.contentType(MediaType.APPLICATION_JSON)
							.content("""
									{
									  "accountId": "%s",
									  "source": "%s",
									  "operations": [{
									    "sourceOperationId": "spoof-%s",
									    "sourceOrder": 1,
									    "occurredAt": "2026-11-05T09:00:00Z",
									    "type": "DEPOSIT",
									    "amount": 10,
									    "currency": "RUB"
									  }]
									}
									""".formatted(accountId, spoofed, spoofed)))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.source").value("GENERIC_JSON"))
					.andReturn();
			UUID batchId = UUID.fromString(objectMapper.readTree(result.getResponse().getContentAsString()).get("id").asText());
			assertThat(importService.getById(batchId).source()).isEqualTo(OperationSource.GENERIC_JSON);
		}
	}

	@Test
	void htmlUpload_alwaysCreatesGenericJsonBatch() throws Exception {
		UUID accountId = createAccount("Import html source", "OTHER", "RUB");
		MockMultipartFile file = new MockMultipartFile(
				"file",
				"ops.json",
				"application/json",
				"""
						{"operations":[{
						  "sourceOperationId":"html-src-1",
						  "sourceOrder":1,
						  "occurredAt":"2026-11-06T09:00:00Z",
						  "type":"DEPOSIT",
						  "amount":15,
						  "currency":"RUB"
						}]}
						""".getBytes(StandardCharsets.UTF_8)
		);
		MvcResult upload = mockMvc.perform(multipart("/imports/preview")
						.file(file)
						.param("accountId", accountId.toString())
						.param("source", "T_INVESTMENTS"))
				.andExpect(status().is3xxRedirection())
				.andReturn();
		UUID batchId = UUID.fromString(upload.getResponse().getRedirectedUrl().replaceAll(".*batchId=([^&]+).*", "$1"));
		assertThat(importService.getById(batchId).source()).isEqualTo(OperationSource.GENERIC_JSON);
	}

	@Test
	void manualOperationApi_rejectsBrokerSource() throws Exception {
		UUID accountId = createAccount("Manual source guard", "OTHER", "RUB");
		mockMvc.perform(post("/api/operations")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "accountId": "%s",
								  "occurredAt": "2026-11-07T09:00:00Z",
								  "type": "DEPOSIT",
								  "amount": 10,
								  "currency": "RUB",
								  "externalId": "manual-broker-spoof",
								  "source": "T_INVESTMENTS"
								}
								""".formatted(accountId)))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_OPERATION_SOURCE"));
		assertThat(operationRepository.countByAccountId(accountId)).isZero();
	}

	@Test
	void manualOperationApi_alwaysPersistsManualSource() throws Exception {
		UUID accountId = createAccount("Manual persist", "OTHER", "RUB");
		mockMvc.perform(post("/api/operations")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "accountId": "%s",
								  "occurredAt": "2026-11-07T10:00:00Z",
								  "type": "DEPOSIT",
								  "amount": 25,
								  "currency": "RUB",
								  "externalId": "manual-no-source"
								}
								""".formatted(accountId)))
				.andExpect(status().is2xxSuccessful())
				.andExpect(jsonPath("$.source").value("MANUAL"));

		mockMvc.perform(post("/api/operations")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "accountId": "%s",
								  "occurredAt": "2026-11-07T11:00:00Z",
								  "type": "DEPOSIT",
								  "amount": 15,
								  "currency": "RUB",
								  "externalId": "manual-explicit",
								  "source": "MANUAL"
								}
								""".formatted(accountId)))
				.andExpect(status().is2xxSuccessful())
				.andExpect(jsonPath("$.source").value("MANUAL"));

		assertThat(operationRepository.findAllByAccountIdOrdered(accountId))
				.allMatch(op -> op.getSource() == OperationSource.MANUAL);
	}

	@Test
	void applicationService_acceptsFutureBrokerSourceDirectly() throws Exception {
		UUID accountId = createAccount("Broker direct", "OTHER", "RUB");
		NormalizedImportBatch batch = new NormalizedImportBatch(
				accountId,
				OperationSource.T_INVESTMENTS,
				List.of(new NormalizedImportOperation(
						"t-direct-1",
						1,
						java.time.Instant.parse("2026-11-08T09:00:00Z"),
						com.evinfraspace.CapitalTracker.operation.OperationType.DEPOSIT,
						null,
						null,
						null,
						new BigDecimal("42"),
						null,
						com.evinfraspace.CapitalTracker.common.CurrencyCode.RUB,
						null
				))
		);
		ImportBatchResponse preview = importService.preview(batch);
		assertThat(preview.source()).isEqualTo(OperationSource.T_INVESTMENTS);
		ImportBatchResponse confirmed = importService.confirm(preview.id());
		assertThat(confirmed.status()).isEqualTo(ImportBatchStatus.CONFIRMED);
		assertThat(operationRepository.findAllByAccountIdOrdered(accountId).getFirst().getSource())
				.isEqualTo(OperationSource.T_INVESTMENTS);
	}

	@Test
	void sourceOrder_missingOrNegative_returns400_zeroAllowed() throws Exception {
		UUID accountId = createAccount("Source order required", "OTHER", "RUB");

		mockMvc.perform(post("/api/operation-imports/preview")
						.contentType(MediaType.APPLICATION_JSON)
						.content(previewJson(accountId, null, """
								[{
								  "sourceOperationId": "missing-order",
								  "occurredAt": "2026-11-12T09:00:00Z",
								  "type": "DEPOSIT",
								  "amount": 1,
								  "currency": "RUB"
								}]
								""")))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));

		mockMvc.perform(post("/api/operation-imports/preview")
						.contentType(MediaType.APPLICATION_JSON)
						.content(previewJson(accountId, null, """
								[{
								  "sourceOperationId": "neg-order",
								  "sourceOrder": -1,
								  "occurredAt": "2026-11-12T09:00:00Z",
								  "type": "DEPOSIT",
								  "amount": 1,
								  "currency": "RUB"
								}]
								""")))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));

		mockMvc.perform(post("/api/operation-imports/preview")
						.contentType(MediaType.APPLICATION_JSON)
						.content(previewJson(accountId, null, """
								[{
								  "sourceOperationId": "zero-order",
								  "sourceOrder": 0,
								  "occurredAt": "2026-11-12T09:00:00Z",
								  "type": "DEPOSIT",
								  "amount": 3,
								  "currency": "RUB"
								}]
								""")))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.confirmable").value(true))
				.andExpect(jsonPath("$.items[0].sourceOrder").value(0));
	}

	@Test
	void htmlMultipart_missingSourceOrder_returnsValidationErrorWithoutSideEffects() throws Exception {
		UUID accountId = createAccount("HTML missing order", "OTHER", "RUB");
		long batchesBefore = countRows("operation_import_batch");
		long itemsBefore = countRows("operation_import_item");
		long opsBefore = operationRepository.countByAccountId(accountId);

		MockMultipartFile file = new MockMultipartFile(
				"file",
				"missing-order.json",
				"application/json",
				"""
						{
						  "accountId": "%s",
						  "operations": [
						    {
						      "sourceOperationId": "missing-order",
						      "occurredAt": "2026-07-29T07:00:00Z",
						      "type": "DEPOSIT",
						      "amount": 100000.00,
						      "currency": "RUB"
						    }
						  ]
						}
						""".formatted(accountId).getBytes(StandardCharsets.UTF_8)
		);

		MvcResult result = mockMvc.perform(multipart("/imports/preview")
						.file(file)
						.param("accountId", accountId.toString()))
				.andExpect(status().isOk())
				.andExpect(view().name("imports"))
				.andExpect(model().attribute("errorCode", "INVALID_IMPORT_FILE"))
				.andExpect(model().attributeExists("errorMessage"))
				.andReturn();

		String errorMessage = String.valueOf(result.getModelAndView().getModel().get("errorMessage"));
		assertThat(errorMessage).contains("operations[0].sourceOrder");
		assertThat(result.getResponse().getContentAsString()).doesNotContain("NullPointerException");
		assertThat(countRows("operation_import_batch")).isEqualTo(batchesBefore);
		assertThat(countRows("operation_import_item")).isEqualTo(itemsBefore);
		assertThat(operationRepository.countByAccountId(accountId)).isEqualTo(opsBefore);
	}

	@Test
	void htmlMultipart_negativeSourceOrder_returnsValidationErrorWithoutSideEffects() throws Exception {
		UUID accountId = createAccount("HTML negative order", "OTHER", "RUB");
		long batchesBefore = countRows("operation_import_batch");
		long itemsBefore = countRows("operation_import_item");
		long opsBefore = operationRepository.countByAccountId(accountId);

		MockMultipartFile file = new MockMultipartFile(
				"file",
				"negative-order.json",
				"application/json",
				"""
						{
						  "accountId": "%s",
						  "operations": [
						    {
						      "sourceOperationId": "negative-order",
						      "sourceOrder": -1,
						      "occurredAt": "2026-07-29T07:00:00Z",
						      "type": "DEPOSIT",
						      "amount": 100000.00,
						      "currency": "RUB"
						    }
						  ]
						}
						""".formatted(accountId).getBytes(StandardCharsets.UTF_8)
		);

		MvcResult result = mockMvc.perform(multipart("/imports/preview")
						.file(file)
						.param("accountId", accountId.toString()))
				.andExpect(status().isOk())
				.andExpect(view().name("imports"))
				.andExpect(model().attribute("errorCode", "INVALID_IMPORT_FILE"))
				.andExpect(model().attributeExists("errorMessage"))
				.andReturn();

		String errorMessage = String.valueOf(result.getModelAndView().getModel().get("errorMessage"));
		assertThat(errorMessage).contains("operations[0].sourceOrder");
		assertThat(countRows("operation_import_batch")).isEqualTo(batchesBefore);
		assertThat(countRows("operation_import_item")).isEqualTo(itemsBefore);
		assertThat(operationRepository.countByAccountId(accountId)).isEqualTo(opsBefore);
	}

	@Test
	void htmlMultipart_zeroAndDuplicateSourceOrder_allowed() throws Exception {
		UUID accountId = createAccount("HTML zero order", "OTHER", "RUB");

		MockMultipartFile zeroOrder = new MockMultipartFile(
				"file",
				"zero-order.json",
				"application/json",
				"""
						{"operations":[{
						  "sourceOperationId":"html-zero",
						  "sourceOrder":0,
						  "occurredAt":"2026-07-29T07:00:00Z",
						  "type":"DEPOSIT",
						  "amount":100,
						  "currency":"RUB"
						}]}
						""".getBytes(StandardCharsets.UTF_8)
		);
		MvcResult zeroUpload = mockMvc.perform(multipart("/imports/preview")
						.file(zeroOrder)
						.param("accountId", accountId.toString()))
				.andExpect(status().is3xxRedirection())
				.andReturn();
		UUID zeroBatchId = UUID.fromString(
				zeroUpload.getResponse().getRedirectedUrl().replaceAll(".*batchId=([^&]+).*", "$1")
		);
		assertThat(importService.getById(zeroBatchId).items().getFirst().sourceOrder()).isZero();

		MockMultipartFile duplicateOrder = new MockMultipartFile(
				"file",
				"dup-order.json",
				"application/json",
				"""
						{"operations":[
						  {
						    "sourceOperationId":"html-dup-a",
						    "sourceOrder":1,
						    "occurredAt":"2026-07-29T08:00:00Z",
						    "type":"DEPOSIT",
						    "amount":10,
						    "currency":"RUB"
						  },
						  {
						    "sourceOperationId":"html-dup-b",
						    "sourceOrder":1,
						    "occurredAt":"2026-07-29T08:00:00Z",
						    "type":"DEPOSIT",
						    "amount":20,
						    "currency":"RUB"
						  }
						]}
						""".getBytes(StandardCharsets.UTF_8)
		);
		MvcResult dupUpload = mockMvc.perform(multipart("/imports/preview")
						.file(duplicateOrder)
						.param("accountId", accountId.toString()))
				.andExpect(status().is3xxRedirection())
				.andReturn();
		UUID dupBatchId = UUID.fromString(
				dupUpload.getResponse().getRedirectedUrl().replaceAll(".*batchId=([^&]+).*", "$1")
		);
		ImportBatchResponse dupPreview = importService.getById(dupBatchId);
		assertThat(dupPreview.confirmable()).isTrue();
		assertThat(dupPreview.items()).hasSize(2);
		assertThat(dupPreview.items()).allMatch(item -> item.sourceOrder() == 1);
	}

	@Test
	void htmlMultipart_invalidOrEmptyJson_returnsFileErrorWithoutSideEffects() throws Exception {
		UUID accountId = createAccount("HTML bad json", "OTHER", "RUB");
		long batchesBefore = countRows("operation_import_batch");
		long itemsBefore = countRows("operation_import_item");
		long opsBefore = operationRepository.countByAccountId(accountId);

		MockMultipartFile broken = new MockMultipartFile(
				"file",
				"broken.json",
				"application/json",
				"{ not-json".getBytes(StandardCharsets.UTF_8)
		);
		mockMvc.perform(multipart("/imports/preview")
						.file(broken)
						.param("accountId", accountId.toString()))
				.andExpect(status().isOk())
				.andExpect(view().name("imports"))
				.andExpect(model().attribute("errorCode", "INVALID_IMPORT_FILE"))
				.andExpect(model().attributeExists("errorMessage"));

		MockMultipartFile empty = new MockMultipartFile(
				"file",
				"empty.json",
				"application/json",
				new byte[0]
		);
		mockMvc.perform(multipart("/imports/preview")
						.file(empty)
						.param("accountId", accountId.toString()))
				.andExpect(status().isOk())
				.andExpect(view().name("imports"))
				.andExpect(model().attribute("errorCode", "INVALID_IMPORT_FILE"))
				.andExpect(model().attributeExists("errorMessage"));

		assertThat(countRows("operation_import_batch")).isEqualTo(batchesBefore);
		assertThat(countRows("operation_import_item")).isEqualTo(itemsBefore);
		assertThat(operationRepository.countByAccountId(accountId)).isEqualTo(opsBefore);
	}

	@Test
	void importsPage_showsFixedGenericJsonSourceWithoutSelect() throws Exception {
		mockMvc.perform(get("/imports"))
				.andExpect(status().isOk())
				.andExpect(content().string(org.hamcrest.Matchers.containsString("Источник: GENERIC_JSON")))
				.andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("name=\"source\""))))
				.andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("<select name=\"source\""))));
	}

	@Test
	void timelineAttribution_sameOccurredAt_usesTimelineOrderAndSkipsConflictOnConfirm() throws Exception {
		UUID accountId = createAccount("Attr same time", "OTHER", "RUB");
		UUID instrumentId = createInstrument("ATTR", "Attr Stock", "STOCK", "RUB");
		createManualOperation(accountId, "2026-03-01T09:00:00Z", "DEPOSIT", 10000, "attr-base-dep");

		MvcResult existingWd = mockMvc.perform(post("/api/operation-imports/preview")
						.contentType(MediaType.APPLICATION_JSON)
						.content(previewJson(accountId, null, """
								[{
								  "sourceOperationId": "m-existing-wd",
								  "sourceOrder": 5,
								  "occurredAt": "2026-03-10T09:00:00Z",
								  "type": "WITHDRAWAL",
								  "amount": 9000,
								  "currency": "RUB"
								}]
								""")))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.confirmable").value(true))
				.andReturn();
		UUID existingBatch = UUID.fromString(
				objectMapper.readTree(existingWd.getResponse().getContentAsString()).get("id").asText()
		);
		mockMvc.perform(post("/api/operation-imports/{id}/confirm", existingBatch))
				.andExpect(status().isOk());

		long before = operationRepository.countByAccountId(accountId);
		MvcResult preview = mockMvc.perform(post("/api/operation-imports/preview")
						.contentType(MediaType.APPLICATION_JSON)
						.content(previewJson(accountId, instrumentId, """
								[
								  {
								    "sourceOperationId": "z-late-candidate",
								    "sourceOrder": 5,
								    "occurredAt": "2026-03-10T09:00:00Z",
								    "type": "DEPOSIT",
								    "amount": 1,
								    "currency": "RUB"
								  },
								  {
								    "sourceOperationId": "a-breaker",
								    "sourceOrder": 5,
								    "occurredAt": "2026-03-10T09:00:00Z",
								    "type": "BUY",
								    "instrumentId": "%s",
								    "quantity": 5,
								    "unitPrice": 1000,
								    "currency": "RUB"
								  }
								]
								""".formatted(instrumentId))))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.confirmable").value(true))
				.andReturn();

		JsonNode body = objectMapper.readTree(preview.getResponse().getContentAsString());
		JsonNode breaker = null;
		JsonNode late = null;
		for (JsonNode item : body.get("items")) {
			if ("a-breaker".equals(item.get("sourceOperationId").asText())) {
				breaker = item;
			}
			if ("z-late-candidate".equals(item.get("sourceOperationId").asText())) {
				late = item;
			}
		}
		assertThat(breaker).isNotNull();
		assertThat(late).isNotNull();
		assertThat(breaker.get("errorCode").asText()).isEqualTo("TIMELINE_VIOLATION");
		assertThat(breaker.get("errorMessage").asText()).contains("subsequent existing operation");
		assertThat(breaker.get("errorMessage").asText()).contains("WITHDRAWAL");
		assertThat(late.get("errorCode").isNull()).isTrue();

		UUID batchId = UUID.fromString(body.get("id").asText());
		mockMvc.perform(post("/api/operation-imports/{id}/confirm", batchId))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("CONFIRMED"));
		assertThat(operationRepository.countByAccountId(accountId)).isEqualTo(before + 1);
		assertThat(operationRepository.findAllByAccountIdOrdered(accountId))
				.noneMatch(o -> "a-breaker".equals(o.getExternalId()));
		assertThat(operationRepository.findAllByAccountIdOrdered(accountId))
				.anyMatch(o -> "z-late-candidate".equals(o.getExternalId()));
	}

	@Test
	void timelineAttribution_conflictOnImportRow_sameOccurredAt_usesSourceOperationId() throws Exception {
		UUID accountId = createAccount("Attr import fail", "OTHER", "RUB");
		MvcResult preview = mockMvc.perform(post("/api/operation-imports/preview")
						.contentType(MediaType.APPLICATION_JSON)
						.content(previewJson(accountId, null, """
								[
								  {
								    "sourceOperationId": "safe-dep",
								    "sourceOrder": 0,
								    "occurredAt": "2026-03-15T09:00:00Z",
								    "type": "DEPOSIT",
								    "amount": 10,
								    "currency": "RUB"
								  },
								  {
								    "sourceOperationId": "bad-wd",
								    "sourceOrder": 0,
								    "occurredAt": "2026-03-15T09:00:00Z",
								    "type": "WITHDRAWAL",
								    "amount": 100,
								    "currency": "RUB"
								  }
								]
								""")))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.confirmable").value(true))
				.andReturn();

		JsonNode items = objectMapper.readTree(preview.getResponse().getContentAsString()).get("items");
		for (JsonNode item : items) {
			if ("bad-wd".equals(item.get("sourceOperationId").asText())) {
				assertThat(item.get("errorCode").asText()).isEqualTo("INSUFFICIENT_CASH");
			}
			else {
				assertThat(item.get("errorCode").isNull()).isTrue();
			}
		}
		UUID batchId = UUID.fromString(objectMapper.readTree(preview.getResponse().getContentAsString()).get("id").asText());
		mockMvc.perform(post("/api/operation-imports/{id}/confirm", batchId))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("CONFIRMED"));
		assertThat(operationRepository.findAllByAccountIdOrdered(accountId))
				.extracting(o -> o.getExternalId())
				.containsExactly("safe-dep");
	}

	@Test
	void list_stableOrderByCreatedAtThenId_andMatchesHtml() throws Exception {
		UUID accountId = createAccount("Stable pages", "OTHER", "RUB");
		java.time.Instant sharedCreatedAt = java.time.Instant.parse("2026-11-20T12:00:00Z");
		List<UUID> batchIds = new ArrayList<>();
		for (int i = 0; i < 4; i++) {
			MvcResult preview = mockMvc.perform(post("/api/operation-imports/preview")
							.contentType(MediaType.APPLICATION_JSON)
							.content(previewJson(accountId, null, """
									[{"sourceOperationId":"stable-%d","sourceOrder":0,"occurredAt":"2026-11-20T09:00:00Z","type":"DEPOSIT","amount":1,"currency":"RUB"}]
									""".formatted(i))))
					.andExpect(status().isOk())
					.andReturn();
			UUID batchId = UUID.fromString(objectMapper.readTree(preview.getResponse().getContentAsString()).get("id").asText());
			batchIds.add(batchId);
			jdbcTemplate.update(
					"UPDATE operation_import_batch SET created_at = ? WHERE id = ?",
					java.sql.Timestamp.from(sharedCreatedAt),
					batchId
			);
		}

		MvcResult allPages = mockMvc.perform(get("/api/operation-imports")
						.param("accountId", accountId.toString())
						.param("page", "0")
						.param("size", "20"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.content.length()").value(4))
				.andReturn();
		List<UUID> expectedOrder = readBatchIds(allPages);
		assertThat(expectedOrder).hasSize(4).containsExactlyInAnyOrderElementsOf(batchIds);

		MvcResult page0 = mockMvc.perform(get("/api/operation-imports")
						.param("accountId", accountId.toString())
						.param("page", "0")
						.param("size", "2"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.content.length()").value(2))
				.andExpect(jsonPath("$.totalElements").value(4))
				.andReturn();
		MvcResult page1 = mockMvc.perform(get("/api/operation-imports")
						.param("accountId", accountId.toString())
						.param("page", "1")
						.param("size", "2"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.content.length()").value(2))
				.andReturn();
		MvcResult page0Again = mockMvc.perform(get("/api/operation-imports")
						.param("accountId", accountId.toString())
						.param("page", "0")
						.param("size", "2"))
				.andExpect(status().isOk())
				.andReturn();

		List<UUID> restPage0 = readBatchIds(page0);
		List<UUID> restPage1 = readBatchIds(page1);
		List<UUID> restPage0Again = readBatchIds(page0Again);

		assertThat(restPage0).containsExactly(expectedOrder.get(0), expectedOrder.get(1));
		assertThat(restPage1).containsExactly(expectedOrder.get(2), expectedOrder.get(3));
		assertThat(restPage0).doesNotContainAnyElementsOf(restPage1);
		assertThat(restPage0Again).containsExactlyElementsOf(restPage0);

		mockMvc.perform(get("/api/operation-imports")
						.param("accountId", accountId.toString())
						.param("source", "GENERIC_JSON")
						.param("status", "PREVIEWED")
						.param("page", "0")
						.param("size", "20"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.content.length()").value(4));

		MvcResult html = mockMvc.perform(get("/imports").param("accountId", accountId.toString()))
				.andExpect(status().isOk())
				.andExpect(model().attributeExists("batches"))
				.andReturn();
		@SuppressWarnings("unchecked")
		List<com.evinfraspace.CapitalTracker.operationimport.dto.OperationImportBatchSummary> batches =
				(List<com.evinfraspace.CapitalTracker.operationimport.dto.OperationImportBatchSummary>) html.getModelAndView()
						.getModel()
						.get("batches");
		List<UUID> htmlOrder = batches.stream().map(b -> b.batchId()).toList();
		assertThat(htmlOrder).containsExactlyElementsOf(expectedOrder);
	}

	private List<UUID> readBatchIds(MvcResult result) throws Exception {
		JsonNode content = objectMapper.readTree(result.getResponse().getContentAsString()).get("content");
		List<UUID> ids = new ArrayList<>();
		for (JsonNode node : content) {
			ids.add(UUID.fromString(node.get("batchId").asText()));
		}
		return ids;
	}

	@Test
	void list_paginatesAndRejectsOversizedPage() throws Exception {
		UUID accountId = createAccount("Import pages", "OTHER", "RUB");
		for (int i = 0; i < 3; i++) {
			mockMvc.perform(post("/api/operation-imports/preview")
							.contentType(MediaType.APPLICATION_JSON)
							.content(previewJson(accountId, null, """
									[{"sourceOperationId":"page-%d","sourceOrder":1,"occurredAt":"2026-11-09T09:00:00Z","type":"DEPOSIT","amount":1,"currency":"RUB"}]
									""".formatted(i))))
					.andExpect(status().isOk());
		}

		mockMvc.perform(get("/api/operation-imports")
						.param("accountId", accountId.toString())
						.param("page", "0")
						.param("size", "20"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.content.length()").value(org.hamcrest.Matchers.lessThanOrEqualTo(20)))
				.andExpect(jsonPath("$.content.length()").value(3))
				.andExpect(jsonPath("$.content[0].items").doesNotExist());

		mockMvc.perform(get("/api/operation-imports")
						.param("accountId", accountId.toString())
						.param("page", "0")
						.param("size", "2"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.content.length()").value(2))
				.andExpect(jsonPath("$.totalElements").value(3));

		mockMvc.perform(get("/api/operation-imports")
						.param("accountId", accountId.toString())
						.param("page", "1")
						.param("size", "2"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.content.length()").value(1));

		mockMvc.perform(get("/api/operation-imports")
						.param("accountId", accountId.toString())
						.param("size", "101"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_PAGE_SIZE"));
	}

	@Test
	void importsPage_usesSummariesWithoutLoadingAllItems() throws Exception {
		UUID accountId = createAccount("Import ui list", "OTHER", "RUB");
		MvcResult preview = mockMvc.perform(post("/api/operation-imports/preview")
						.contentType(MediaType.APPLICATION_JSON)
						.content(previewJson(accountId, null, """
								[
								  {"sourceOperationId":"ui-list-1","sourceOrder":1,"occurredAt":"2026-11-10T09:00:00Z","type":"DEPOSIT","amount":5,"currency":"RUB"},
								  {"sourceOperationId":"ui-list-2","sourceOrder":2,"occurredAt":"2026-11-10T10:00:00Z","type":"DEPOSIT","amount":5,"currency":"RUB"}
								]
								""")))
				.andExpect(status().isOk())
				.andReturn();
		UUID batchId = UUID.fromString(objectMapper.readTree(preview.getResponse().getContentAsString()).get("id").asText());

		MvcResult page = mockMvc.perform(get("/imports").param("accountId", accountId.toString()))
				.andExpect(status().isOk())
				.andExpect(model().attributeExists("batches"))
				.andReturn();
		@SuppressWarnings("unchecked")
		List<com.evinfraspace.CapitalTracker.operationimport.dto.OperationImportBatchSummary> batches =
				(List<com.evinfraspace.CapitalTracker.operationimport.dto.OperationImportBatchSummary>) page.getModelAndView()
						.getModel()
						.get("batches");
		assertThat(batches).isNotEmpty();
		assertThat(batches.getFirst()).isInstanceOf(
				com.evinfraspace.CapitalTracker.operationimport.dto.OperationImportBatchSummary.class
		);
		assertThat(batches.stream().anyMatch(b -> b.batchId().equals(batchId))).isTrue();

		mockMvc.perform(get("/imports").param("batchId", batchId.toString()).param("accountId", accountId.toString()))
				.andExpect(status().isOk())
				.andExpect(model().attributeExists("preview"))
				.andExpect(content().string(org.hamcrest.Matchers.containsString("ui-list-1")));
	}

	@Test
	void fk_rejectsUnknownImportBatchAndCreatedOperationIds() throws Exception {
		UUID accountId = createAccount("Import fk", "OTHER", "RUB");
		UUID missingBatch = UUID.randomUUID();
		UUID opId = UUID.randomUUID();
		assertThatThrownBy(() -> jdbcTemplate.update("""
						INSERT INTO portfolio_operation (
						  id, account_id, occurred_at, operation_type, amount, fee, currency, source, created_at, import_batch_id
						) VALUES (?, ?, now(), 'DEPOSIT', 1, 0, 'RUB', 'GENERIC_JSON', now(), ?)
						""", opId, accountId, missingBatch))
				.isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);

		UUID realBatch = importService.preview(new NormalizedImportBatch(
				accountId,
				OperationSource.GENERIC_JSON,
				List.of(new NormalizedImportOperation(
						"fk-item-1",
						1,
						java.time.Instant.parse("2026-11-11T09:00:00Z"),
						com.evinfraspace.CapitalTracker.operation.OperationType.DEPOSIT,
						null,
						null,
						null,
						new BigDecimal("1"),
						null,
						com.evinfraspace.CapitalTracker.common.CurrencyCode.RUB,
						null
				))
		)).id();
		UUID itemId = importService.getById(realBatch).items().getFirst().id();
		assertThatThrownBy(() -> jdbcTemplate.update("""
						UPDATE operation_import_item
						SET created_portfolio_operation_id = ?
						WHERE id = ?
						""", UUID.randomUUID(), itemId))
				.isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
	}

	@Test
	void confirm_rejectsWhenCashReducedBetweenPreviewAndConfirm() throws Exception {
		UUID accountId = createAccount("Import cash race", "OTHER", "RUB");
		UUID instrumentId = createInstrument("CASHR", "Cash Race", "STOCK", "RUB");
		createManualOperation(accountId, "2026-12-01T09:00:00Z", "DEPOSIT", 10000, "cash-race-dep");

		MvcResult preview = mockMvc.perform(post("/api/operation-imports/preview")
						.contentType(MediaType.APPLICATION_JSON)
						.content(previewJson(accountId, instrumentId, """
								[{
								  "sourceOperationId": "cash-race-buy",
								  "sourceOrder": 1,
								  "occurredAt": "2026-12-02T09:00:00Z",
								  "type": "BUY",
								  "instrumentId": "%s",
								  "quantity": 10,
								  "unitPrice": 1000,
								  "currency": "RUB"
								}]
								""".formatted(instrumentId))))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.confirmable").value(true))
				.andReturn();
		UUID batchId = UUID.fromString(objectMapper.readTree(preview.getResponse().getContentAsString()).get("id").asText());
		long before = operationRepository.countByAccountId(accountId);

		createManualOperation(accountId, "2026-12-01T12:00:00Z", "WITHDRAWAL", 5000, "cash-race-wd");

		mockMvc.perform(post("/api/operation-imports/{id}/confirm", batchId))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.confirmable").value(false));
		assertThat(operationRepository.countByAccountId(accountId)).isEqualTo(before + 1);
		assertThat(operationRepository.findAllByAccountIdOrdered(accountId))
				.noneMatch(o -> "cash-race-buy".equals(o.getExternalId()));
	}

	@Test
	void rawPayload_isStoredButNotUsedInCalculations() throws Exception {
		UUID accountId = createAccount("Import raw", "OTHER", "RUB");
		NormalizedImportBatch batch = new NormalizedImportBatch(
				accountId,
				OperationSource.GENERIC_JSON,
				List.of(new NormalizedImportOperation(
						"raw-1",
						1,
						java.time.Instant.parse("2026-10-01T09:00:00Z"),
						com.evinfraspace.CapitalTracker.operation.OperationType.DEPOSIT,
						null,
						null,
						null,
						new BigDecimal("777"),
						null,
						com.evinfraspace.CapitalTracker.common.CurrencyCode.RUB,
						"{\"amount\":999999,\"secret\":\"should-not-affect-calc\"}"
				))
		);
		ImportBatchResponse preview = importService.preview(batch);
		assertThat(preview.confirmable()).isTrue();
		ImportBatchResponse confirmed = importService.confirm(preview.id());
		assertThat(confirmed.status()).isEqualTo(ImportBatchStatus.CONFIRMED);
		var op = operationRepository.findAllByAccountIdOrdered(accountId).getFirst();
		assertThat(op.getAmount()).isEqualByComparingTo("777.00");
		assertThatThrownBy(() -> importService.getById(UUID.randomUUID()))
				.isInstanceOf(DomainException.class)
				.extracting(ex -> ((DomainException) ex).getCode())
				.isEqualTo("IMPORT_BATCH_NOT_FOUND");
	}

	private long countRows(String table) {
		Long count = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM " + table, Long.class);
		return count == null ? 0L : count;
	}

	private String previewJson(UUID accountId, UUID ignoredInstrumentId, String operationsArray) {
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

	private void createManualOperation(
			UUID accountId,
			String occurredAt,
			String type,
			int amount,
			String externalId
	) throws Exception {
		mockMvc.perform(post("/api/operations")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "accountId": "%s",
								  "occurredAt": "%s",
								  "type": "%s",
								  "amount": %d,
								  "currency": "RUB",
								  "externalId": "%s",
								  "source": "MANUAL"
								}
								""".formatted(accountId, occurredAt, type, amount, externalId)))
				.andExpect(status().is2xxSuccessful());
	}
}
