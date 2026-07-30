package com.evinfraspace.CapitalTracker.tinvest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import com.evinfraspace.CapitalTracker.common.error.DomainException;
import com.evinfraspace.CapitalTracker.support.PostgresTestcontainersConfiguration;
import com.evinfraspace.CapitalTracker.tinvest.application.TInvestAccountService;
import com.evinfraspace.CapitalTracker.tinvest.application.TInvestDiscoveryService;
import com.evinfraspace.CapitalTracker.tinvest.application.TInvestInstrumentLinkService;
import com.evinfraspace.CapitalTracker.tinvest.domain.DiscoveryRunStatus;
import com.evinfraspace.CapitalTracker.tinvest.domain.TInvestAccountData;
import com.evinfraspace.CapitalTracker.tinvest.domain.TInvestInstrumentData;
import com.evinfraspace.CapitalTracker.tinvest.domain.TInvestMoneyAmount;
import com.evinfraspace.CapitalTracker.tinvest.domain.TInvestOperationData;
import com.evinfraspace.CapitalTracker.tinvest.domain.TInvestTradeData;
import com.evinfraspace.CapitalTracker.tinvest.dto.CreateDiscoveryRunRequest;
import com.evinfraspace.CapitalTracker.tinvest.dto.DiscoveryRunResponse;
import com.evinfraspace.CapitalTracker.tinvest.dto.LinkExternalAccountRequest;
import com.evinfraspace.CapitalTracker.tinvest.dto.LinkInstrumentRequest;
import com.evinfraspace.CapitalTracker.tinvest.support.FakeTInvestGateway;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@SpringBootTest
@Import({PostgresTestcontainersConfiguration.class, TInvestDiscoveryIntegrationTest.FakeGatewayConfig.class})
@TestPropertySource(properties = {
		"capital-tracker.t-invest.enabled=true",
		"capital-tracker.t-invest.token=test-token-not-real",
		"capital-tracker.t-invest.max-pages=3",
		"capital-tracker.t-invest.max-operations=5",
		"capital-tracker.t-invest.page-limit=2"
})
class TInvestDiscoveryIntegrationTest {

	@TestConfiguration
	static class FakeGatewayConfig {
		@Bean
		@Primary
		FakeTInvestGateway fakeTInvestGateway() {
			return new FakeTInvestGateway();
		}
	}

	@Autowired
	private WebApplicationContext webApplicationContext;

	@Autowired
	private ObjectMapper objectMapper;

	@Autowired
	private FakeTInvestGateway gateway;

	@Autowired
	private TInvestAccountService accountService;

	@Autowired
	private TInvestDiscoveryService discoveryService;

	@Autowired
	private TInvestInstrumentLinkService instrumentLinkService;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	private MockMvc mockMvc;

	@BeforeEach
	void setUp() {
		mockMvc = MockMvcBuilders.webAppContextSetup(webApplicationContext).build();
		jdbcTemplate.update("DELETE FROM t_invest_discovered_trade");
		jdbcTemplate.update("DELETE FROM t_invest_discovered_operation");
		jdbcTemplate.update("DELETE FROM t_invest_discovered_instrument");
		jdbcTemplate.update("DELETE FROM t_invest_discovery_run");
		jdbcTemplate.update("DELETE FROM instrument_external_identifier");
		jdbcTemplate.update("DELETE FROM broker_external_account_link");
		gateway.clear();
	}

	@Test
	void statusDoesNotExposeToken() throws Exception {
		mockMvc.perform(get("/api/t-invest/status"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.enabled").value(true))
				.andExpect(jsonPath("$.tokenPresent").value(true))
				.andExpect(jsonPath("$.token").doesNotExist());
	}

	@Test
	void pageOpensAndHasNoToken() throws Exception {
		MvcResult result = mockMvc.perform(get("/t-invest"))
				.andExpect(status().isOk())
				.andExpect(view().name("t-invest"))
				.andReturn();
		String html = result.getResponse().getContentAsString();
		assertThat(html).doesNotContain("test-token-not-real");
		assertThat(html).doesNotContain("Подтвердить импорт");
		assertThat(html).contains("Discovery сохраняет evidence");
	}

	@Test
	void accountsViaFakeGateway() {
		seedAccount("ext-1");
		assertThat(accountService.listAccounts()).hasSize(1);
		assertThat(accountService.listAccounts().getFirst().externalAccountId()).isEqualTo("ext-1");
	}

	@Test
	void linkExternalAccountOnceOnly() throws Exception {
		seedAccount("ext-link");
		UUID internal = createAccount("Internal", "T_INVESTMENTS", "RUB");
		accountService.linkAccount(new LinkExternalAccountRequest("ext-link", internal));
		assertThatThrownBy(() -> accountService.linkAccount(
				new LinkExternalAccountRequest("ext-link", createAccount("Other", "OTHER", "RUB"))
		)).isInstanceOf(DomainException.class)
				.extracting(ex -> ((DomainException) ex).getCode())
				.isEqualTo(TInvestErrorCodes.T_INVEST_ACCOUNT_LINK_EXISTS);
	}

	@Test
	void unknownAccountHandled() throws Exception {
		seedAccount("ext-known");
		assertThatThrownBy(() -> accountService.linkAccount(
				new LinkExternalAccountRequest("missing", createAccount("A", "OTHER", "RUB"))
		)).isInstanceOf(DomainException.class)
				.extracting(ex -> ((DomainException) ex).getCode())
				.isEqualTo(TInvestErrorCodes.T_INVEST_ACCOUNT_NOT_FOUND);
	}

	@Test
	void singlePageDiscovery() {
		seedAccount("acc-sp");
		seedInstrument("uid-a");
		List<TInvestOperationData> ops = List.of(
				FakeTInvestGateway.op(
						"op-1", "OPERATION_TYPE_INPUT", Instant.parse("2025-06-01T10:00:00Z"),
						null, money("100"), null, List.of()
				)
		);
		gateway.setOperations("acc-sp", ops);
		DiscoveryRunResponse run = discoveryService.runDiscovery(new CreateDiscoveryRunRequest(
				"acc-sp", null,
				Instant.parse("2025-01-01T00:00:00Z"),
				Instant.parse("2025-12-31T23:59:59Z")
		));
		assertThat(run.status()).isEqualTo(DiscoveryRunStatus.COMPLETED);
		assertThat(run.pagesLoaded()).isEqualTo(1);
		assertThat(run.operationsLoaded()).isEqualTo(1);
		assertThat(run.mappedOperations()).isEqualTo(1);
	}

	@Test
	void multiPageAndHasNextFalseAndEmptyCursorStop() {
		seedAccount("acc-mp");
		List<TInvestOperationData> ops = new ArrayList<>();
		for (int i = 0; i < 3; i++) {
			ops.add(FakeTInvestGateway.op(
					"op-" + i, "OPERATION_TYPE_OUTPUT", Instant.parse("2025-06-0" + (i + 1) + "T10:00:00Z"),
					null, money("-10"), null, List.of()
			));
		}
		gateway.setOperations("acc-mp", ops);
		gateway.setForcedPageLimit(2);
		DiscoveryRunResponse run = discoveryService.runDiscovery(new CreateDiscoveryRunRequest(
				"acc-mp", null,
				Instant.parse("2025-01-01T00:00:00Z"),
				Instant.parse("2025-12-31T23:59:59Z")
		));
		assertThat(run.pagesLoaded()).isEqualTo(2);
		assertThat(run.operationsLoaded()).isEqualTo(3);
	}

	@Test
	void repeatingCursorBlocked() {
		seedAccount("acc-rc");
		List<TInvestOperationData> ops = new ArrayList<>();
		for (int i = 0; i < 4; i++) {
			ops.add(FakeTInvestGateway.op(
					"op-r-" + i, "OPERATION_TYPE_INPUT", Instant.parse("2025-06-01T10:00:0" + i + "Z"),
					null, money("1"), null, List.of()
			));
		}
		gateway.setOperations("acc-rc", ops);
		gateway.setForcedPageLimit(2);
		gateway.setRepeatingCursor("1");
		assertThatThrownBy(() -> discoveryService.runDiscovery(new CreateDiscoveryRunRequest(
				"acc-rc", null,
				Instant.parse("2025-01-01T00:00:00Z"),
				Instant.parse("2025-12-31T23:59:59Z")
		))).isInstanceOf(DomainException.class)
				.extracting(ex -> ((DomainException) ex).getCode())
				.isEqualTo(TInvestErrorCodes.T_INVEST_INVALID_RESPONSE);
	}

	@Test
	void maxPagesExceeded() {
		seedAccount("acc-pages");
		List<TInvestOperationData> ops = new ArrayList<>();
		for (int i = 0; i < 10; i++) {
			ops.add(FakeTInvestGateway.op(
					"op-p-" + i, "OPERATION_TYPE_INPUT", Instant.parse("2025-06-01T10:00:0" + (i % 10) + "Z"),
					null, money("1"), null, List.of()
			));
		}
		gateway.setOperations("acc-pages", ops);
		gateway.setForcedPageLimit(2);
		assertThatThrownBy(() -> discoveryService.runDiscovery(new CreateDiscoveryRunRequest(
				"acc-pages", null,
				Instant.parse("2025-01-01T00:00:00Z"),
				Instant.parse("2025-12-31T23:59:59Z")
		))).isInstanceOf(DomainException.class)
				.extracting(ex -> ((DomainException) ex).getCode())
				.isEqualTo(TInvestErrorCodes.T_INVEST_DISCOVERY_LIMIT_EXCEEDED);
	}

	@Test
	void maxOperationsExceeded() {
		seedAccount("acc-ops");
		List<TInvestOperationData> ops = new ArrayList<>();
		for (int i = 0; i < 8; i++) {
			ops.add(FakeTInvestGateway.op(
					"op-o-" + i, "OPERATION_TYPE_INPUT", Instant.parse("2025-06-01T10:00:0" + (i % 10) + "Z"),
					null, money("1"), null, List.of()
			));
		}
		gateway.setOperations("acc-ops", ops);
		gateway.setForcedPageLimit(10);
		assertThatThrownBy(() -> discoveryService.runDiscovery(new CreateDiscoveryRunRequest(
				"acc-ops", null,
				Instant.parse("2025-01-01T00:00:00Z"),
				Instant.parse("2025-12-31T23:59:59Z")
		))).isInstanceOf(DomainException.class)
				.extracting(ex -> ((DomainException) ex).getCode())
				.isEqualTo(TInvestErrorCodes.T_INVEST_DISCOVERY_LIMIT_EXCEEDED);
	}

	@Test
	void pageLimitDoesNotExceedApiMax() {
		seedAccount("acc-lim");
		gateway.setOperations("acc-lim", List.of(
				FakeTInvestGateway.op("x", "OPERATION_TYPE_INPUT", Instant.parse("2025-06-01T10:00:00Z"),
						null, money("1"), null, List.of())
		));
		DiscoveryRunResponse run = discoveryService.runDiscovery(new CreateDiscoveryRunRequest(
				"acc-lim", null,
				Instant.parse("2025-01-01T00:00:00Z"),
				Instant.parse("2025-12-31T23:59:59Z")
		));
		assertThat(run.status()).isEqualTo(DiscoveryRunStatus.COMPLETED);
	}

	@Test
	void instrumentFetchedOncePerUidAndLinkingWorks() throws Exception {
		seedAccount("acc-uid");
		seedInstrument("uid-share");
		UUID instrumentId = createInstrument("SBER", "Sber", "STOCK", "RUB");
		instrumentLinkService.link(new LinkInstrumentRequest("uid-share", instrumentId, "BBG000", "pos-1", "SBER", "TQBR"));
		gateway.setOperations("acc-uid", List.of(
				FakeTInvestGateway.op("b1", "OPERATION_TYPE_BUY", Instant.parse("2025-06-01T10:00:00Z"),
						"uid-share", money("-100"), new BigDecimal("1"),
						List.of(new TInvestTradeData("tn-1", Instant.parse("2025-06-01T10:00:00Z"), BigDecimal.ONE, null))),
				FakeTInvestGateway.op("b2", "OPERATION_TYPE_SELL", Instant.parse("2025-06-02T10:00:00Z"),
						"uid-share", money("110"), new BigDecimal("1"), List.of())
		));
		int before = gateway.instrumentFetchCount();
		DiscoveryRunResponse run = discoveryService.runDiscovery(new CreateDiscoveryRunRequest(
				"acc-uid", null,
				Instant.parse("2025-01-01T00:00:00Z"),
				Instant.parse("2025-12-31T23:59:59Z")
		));
		assertThat(gateway.instrumentFetchCount() - before).isEqualTo(1);
		assertThat(run.mappedOperations()).isEqualTo(2);
		assertThat(run.unresolvedInstruments()).isZero();
	}

	@Test
	void unlinkedUidUnresolvedAndSameTickerDifferentUidNotMerged() {
		seedAccount("acc-unres");
		seedInstrument("uid-1");
		seedInstrument("uid-2");
		gateway.setOperations("acc-unres", List.of(
				FakeTInvestGateway.op("u1", "OPERATION_TYPE_BUY", Instant.parse("2025-06-01T10:00:00Z"),
						"uid-1", money("-1"), BigDecimal.ONE, List.of()),
				FakeTInvestGateway.op("u2", "OPERATION_TYPE_BUY", Instant.parse("2025-06-02T10:00:00Z"),
						"uid-2", money("-1"), BigDecimal.ONE, List.of())
		));
		DiscoveryRunResponse run = discoveryService.runDiscovery(new CreateDiscoveryRunRequest(
				"acc-unres", null,
				Instant.parse("2025-01-01T00:00:00Z"),
				Instant.parse("2025-12-31T23:59:59Z")
		));
		assertThat(run.unresolvedInstruments()).isEqualTo(2);
		assertThat(discoveryService.unresolvedInstruments(run.id())).hasSize(2);
	}

	@Test
	void instrumentFetchErrorDoesNotDropOperations() {
		seedAccount("acc-err");
		gateway.instrumentError("uid-bad", new DomainException(TInvestErrorCodes.INSTRUMENT_FETCH_FAILED, "boom", 502));
		gateway.setOperations("acc-err", List.of(
				FakeTInvestGateway.op("e1", "OPERATION_TYPE_BUY", Instant.parse("2025-06-01T10:00:00Z"),
						"uid-bad", money("-1"), BigDecimal.ONE, List.of()),
				FakeTInvestGateway.op("e2", "OPERATION_TYPE_INPUT", Instant.parse("2025-06-02T10:00:00Z"),
						null, money("5"), null, List.of())
		));
		DiscoveryRunResponse run = discoveryService.runDiscovery(new CreateDiscoveryRunRequest(
				"acc-err", null,
				Instant.parse("2025-01-01T00:00:00Z"),
				Instant.parse("2025-12-31T23:59:59Z")
		));
		assertThat(run.status()).isEqualTo(DiscoveryRunStatus.COMPLETED);
		assertThat(run.operationsLoaded()).isEqualTo(2);
	}

	@Test
	void discoveryDoesNotCreateImportBatchOrPortfolioOperation() throws Exception {
		seedAccount("acc-safe");
		gateway.setOperations("acc-safe", List.of(
				FakeTInvestGateway.op("s1", "OPERATION_TYPE_INPUT", Instant.parse("2025-06-01T10:00:00Z"),
						null, money("1"), null, List.of())
		));
		long batchesBefore = jdbcTemplate.queryForObject("select count(*) from operation_import_batch", Long.class);
		long opsBefore = jdbcTemplate.queryForObject("select count(*) from portfolio_operation", Long.class);
		DiscoveryRunResponse run = discoveryService.runDiscovery(new CreateDiscoveryRunRequest(
				"acc-safe", null,
				Instant.parse("2025-01-01T00:00:00Z"),
				Instant.parse("2025-12-31T23:59:59Z")
		));
		mockMvc.perform(get("/api/t-invest/discovery-runs/{id}", run.id()))
				.andExpect(status().isOk());
		mockMvc.perform(get("/api/t-invest/discovery-runs/{id}/operations", run.id()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.content[0].apiOperationId").value("s1"));
		assertThat(objectMapper.readTree(
				mockMvc.perform(get("/api/t-invest/discovery-runs/{id}/operations", run.id()))
						.andReturn().getResponse().getContentAsString()
		).at("/content/0/rawPayload").isNull()).isTrue();
		MvcResult export = mockMvc.perform(get("/api/t-invest/discovery-runs/{id}/export", run.id()))
				.andExpect(status().isOk())
				.andReturn();
		String body = export.getResponse().getContentAsString();
		assertThat(body).doesNotContain("test-token-not-real");
		assertThat(body).contains("stableIdCandidate");
		assertThat(body).contains("PROVISIONAL");
		assertThat(jdbcTemplate.queryForObject("select count(*) from operation_import_batch", Long.class))
				.isEqualTo(batchesBefore);
		assertThat(jdbcTemplate.queryForObject("select count(*) from portfolio_operation", Long.class))
				.isEqualTo(opsBefore);
	}

	@Test
	void completedDiscoveryRunPreviewsAndConfirmsThroughExistingImportPipeline() throws Exception {
		seedAccount("acc-production-import");
		UUID internalAccountId = createAccount("T-Invest production", "T_INVESTMENTS", "RUB");
		accountService.linkAccount(new LinkExternalAccountRequest("acc-production-import", internalAccountId));
		gateway.setOperations("acc-production-import", List.of(
				FakeTInvestGateway.op(
						"unstable-api-id",
						"OPERATION_TYPE_INPUT",
						Instant.parse("2025-07-01T10:00:00Z"),
						null,
						money("125.50"),
						null,
						List.of()
				)
		));
		DiscoveryRunResponse run = discoveryService.runDiscovery(new CreateDiscoveryRunRequest(
				"acc-production-import",
				null,
				Instant.parse("2025-07-01T00:00:00Z"),
				Instant.parse("2025-07-02T00:00:00Z")
		));

		MvcResult previewResult = mockMvc.perform(
						post("/api/t-invest/discovery-runs/{runId}/import-preview", run.id())
				)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.discoveryRunId").value(run.id().toString()))
				.andExpect(jsonPath("$.preview.source").value("T_INVESTMENTS"))
				.andExpect(jsonPath("$.preview.totalItems").value(1))
				.andExpect(jsonPath("$.preview.newItems").value(1))
				.andExpect(jsonPath("$.statistics.inputOperations").value(1))
				.andExpect(jsonPath("$.statistics.mapped").value(1))
				.andExpect(jsonPath("$.statistics.requiresReview").value(0))
				.andExpect(jsonPath("$.outcomes[0].category").value("MAPPED"))
				.andExpect(jsonPath("$.outcomes[0].sourceOperationIdCandidate").value(
						org.hamcrest.Matchers.matchesPattern("ti:v1:[0-9a-f]{64}")
				))
				.andReturn();
		UUID batchId = UUID.fromString(objectMapper.readTree(
				previewResult.getResponse().getContentAsString()
		).at("/preview/id").asText());
		assertThat(jdbcTemplate.queryForObject(
				"select count(*) from portfolio_operation where account_id = ?",
				Long.class,
				internalAccountId
		)).isZero();

		mockMvc.perform(post("/api/operation-imports/{batchId}/confirm", batchId))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("CONFIRMED"))
				.andExpect(jsonPath("$.importedItems").value(1));
		assertThat(jdbcTemplate.queryForObject(
				"select count(*) from portfolio_operation where account_id = ?",
				Long.class,
				internalAccountId
		)).isEqualTo(1L);

		mockMvc.perform(post("/api/t-invest/discovery-runs/{runId}/import-preview", run.id()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.preview.source").value("T_INVESTMENTS"))
				.andExpect(jsonPath("$.preview.newItems").value(0))
				.andExpect(jsonPath("$.preview.duplicateItems").value(1));
	}

	@Test
	void importPreviewRejectsDiscoveryRunWhoseAccountDiffersFromCurrentLink() throws Exception {
		seedAccount("acc-link-mismatch");
		UUID linkedAccountId = createAccount("Linked T-Invest", "T_INVESTMENTS", "RUB");
		UUID otherAccountId = createAccount("Wrong target", "OTHER", "RUB");
		accountService.linkAccount(new LinkExternalAccountRequest("acc-link-mismatch", linkedAccountId));
		gateway.setOperations("acc-link-mismatch", List.of(
				FakeTInvestGateway.op(
						"mismatch-1", "OPERATION_TYPE_INPUT", Instant.parse("2025-07-02T10:00:00Z"),
						null, money("10"), null, List.of()
				)
		));
		DiscoveryRunResponse run = discoveryService.runDiscovery(new CreateDiscoveryRunRequest(
				"acc-link-mismatch",
				otherAccountId,
				Instant.parse("2025-07-02T00:00:00Z"),
				Instant.parse("2025-07-03T00:00:00Z")
		));

		mockMvc.perform(post("/api/t-invest/discovery-runs/{runId}/import-preview", run.id()))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value(TInvestErrorCodes.T_INVEST_ACCOUNT_LINK_MISMATCH));
	}

	@Test
	void partialMappingDoesNotCreateImportBatch() throws Exception {
		seedAccount("acc-partial-import");
		UUID accountId = createAccount("Partial T-Invest", "T_INVESTMENTS", "RUB");
		accountService.linkAccount(new LinkExternalAccountRequest("acc-partial-import", accountId));
		gateway.setOperations("acc-partial-import", List.of(
				FakeTInvestGateway.op(
						"partial-deposit", "OPERATION_TYPE_INPUT", Instant.parse("2025-07-03T10:00:00Z"),
						null, money("10"), null, List.of()
				),
				FakeTInvestGateway.op(
						"partial-unsupported", "OPERATION_TYPE_FUNDING", Instant.parse("2025-07-03T11:00:00Z"),
						null, money("5"), null, List.of()
				)
		));
		DiscoveryRunResponse run = discoveryService.runDiscovery(new CreateDiscoveryRunRequest(
				"acc-partial-import",
				null,
				Instant.parse("2025-07-03T00:00:00Z"),
				Instant.parse("2025-07-04T00:00:00Z")
		));
		long batchesBefore = jdbcTemplate.queryForObject("select count(*) from operation_import_batch", Long.class);

		mockMvc.perform(post("/api/t-invest/discovery-runs/{runId}/import-preview", run.id()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.preview").isEmpty())
				.andExpect(jsonPath("$.statistics.mapped").value(1))
				.andExpect(jsonPath("$.statistics.ignored").value(1));
		assertThat(jdbcTemplate.queryForObject("select count(*) from operation_import_batch", Long.class))
				.isEqualTo(batchesBefore);
	}

	@Test
	void filtersAndPaginationWork() throws Exception {
		seedAccount("acc-f");
		List<TInvestOperationData> ops = List.of(
				FakeTInvestGateway.op("f1", "OPERATION_TYPE_INPUT", Instant.parse("2025-06-01T10:00:00Z"),
						null, money("1"), null, List.of()),
				FakeTInvestGateway.op("f2", "OPERATION_TYPE_OUTPUT", Instant.parse("2025-06-02T10:00:00Z"),
						null, money("-1"), null, List.of())
		);
		gateway.setOperations("acc-f", ops);
		DiscoveryRunResponse run = discoveryService.runDiscovery(new CreateDiscoveryRunRequest(
				"acc-f", null,
				Instant.parse("2025-01-01T00:00:00Z"),
				Instant.parse("2025-12-31T23:59:59Z")
		));
		mockMvc.perform(get("/api/t-invest/discovery-runs/{id}/operations", run.id())
						.param("operationType", "OPERATION_TYPE_OUTPUT")
						.param("page", "0")
						.param("size", "1"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.totalElements").value(1))
				.andExpect(jsonPath("$.content[0].operationType").value("OPERATION_TYPE_OUTPUT"));
		mockMvc.perform(get("/api/t-invest/discovery-runs/{id}/operation-types", run.id()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$[0].externalOperationType").exists());
	}

	@Test
	void cannotLinkSameUidTwice() throws Exception {
		UUID instrumentId = createInstrument("GAZP", "Gazprom", "STOCK", "RUB");
		instrumentLinkService.link(new LinkInstrumentRequest("uid-x", instrumentId, null, null, null, null));
		assertThatThrownBy(() -> instrumentLinkService.link(
				new LinkInstrumentRequest("uid-x", createInstrument("GAZP2", "Other", "STOCK", "USD"), null, null, null, null)
		)).isInstanceOf(DomainException.class);
	}

	private void seedAccount(String id) {
		gateway.addAccount(new TInvestAccountData(
				id, "Account " + id, "ACCOUNT_TYPE_TINKOFF", "ACCOUNT_STATUS_OPEN",
				Instant.parse("2020-01-01T00:00:00Z"), null, true, "ACCOUNT_ACCESS_LEVEL_READ_ONLY"
		));
	}

	private void seedInstrument(String uid) {
		gateway.addInstrument(new TInvestInstrumentData(
				uid, "pos-" + uid, "FIGI-" + uid, "TICK", "TQBR", "Name", "share", "rub", 1, true, "SECURITY_TRADING_STATUS_NORMAL_TRADING"
		));
	}

	private static TInvestMoneyAmount money(String value) {
		return new TInvestMoneyAmount(new BigDecimal(value), "rub");
	}

	private UUID createAccount(String name, String broker, String currency) throws Exception {
		String body = """
				{"name":"%s","broker":"%s","baseCurrency":"%s"}
				""".formatted(name, broker, currency);
		MvcResult result = mockMvc.perform(post("/api/accounts")
						.contentType(MediaType.APPLICATION_JSON)
						.content(body))
				.andExpect(status().is2xxSuccessful())
				.andReturn();
		JsonNode json = objectMapper.readTree(result.getResponse().getContentAsString());
		return UUID.fromString(json.get("id").asText());
	}

	private UUID createInstrument(String ticker, String name, String type, String currency) throws Exception {
		String body = """
				{"ticker":"%s","name":"%s","type":"%s","currency":"%s"}
				""".formatted(ticker, name, type, currency);
		MvcResult result = mockMvc.perform(post("/api/instruments")
						.contentType(MediaType.APPLICATION_JSON)
						.content(body))
				.andExpect(status().is2xxSuccessful())
				.andReturn();
		JsonNode json = objectMapper.readTree(result.getResponse().getContentAsString());
		return UUID.fromString(json.get("id").asText());
	}
}
