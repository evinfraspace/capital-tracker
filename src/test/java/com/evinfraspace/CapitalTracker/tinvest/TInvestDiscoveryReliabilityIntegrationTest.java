package com.evinfraspace.CapitalTracker.tinvest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import com.evinfraspace.CapitalTracker.common.error.DomainException;
import com.evinfraspace.CapitalTracker.support.PostgresTestcontainersConfiguration;
import com.evinfraspace.CapitalTracker.tinvest.application.TInvestDiscoveryService;
import com.evinfraspace.CapitalTracker.tinvest.application.TInvestInstrumentLinkService;
import com.evinfraspace.CapitalTracker.tinvest.domain.DiscoveryRunStatus;
import com.evinfraspace.CapitalTracker.tinvest.domain.InstrumentFetchStatus;
import com.evinfraspace.CapitalTracker.tinvest.domain.TInvestAccountData;
import com.evinfraspace.CapitalTracker.tinvest.domain.TInvestDiscoveredInstrumentRepository;
import com.evinfraspace.CapitalTracker.tinvest.domain.TInvestInstrumentData;
import com.evinfraspace.CapitalTracker.tinvest.domain.TInvestMoneyAmount;
import com.evinfraspace.CapitalTracker.tinvest.domain.TInvestTradeData;
import com.evinfraspace.CapitalTracker.tinvest.dto.CreateDiscoveryRunRequest;
import com.evinfraspace.CapitalTracker.tinvest.dto.DiscoveryRunResponse;
import com.evinfraspace.CapitalTracker.tinvest.dto.InstrumentLinkReclassifyResponse;
import com.evinfraspace.CapitalTracker.tinvest.dto.LinkInstrumentRequest;
import com.evinfraspace.CapitalTracker.tinvest.support.FakeTInvestGateway;

import jakarta.persistence.EntityManagerFactory;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@SpringBootTest
@Import({PostgresTestcontainersConfiguration.class, TInvestDiscoveryReliabilityIntegrationTest.FakeGatewayConfig.class})
@TestPropertySource(properties = {
		"capital-tracker.t-invest.enabled=true",
		"capital-tracker.t-invest.token=test-token-not-real",
		"capital-tracker.t-invest.max-pages=10",
		"capital-tracker.t-invest.max-operations=200",
		"capital-tracker.t-invest.page-limit=50",
		"capital-tracker.t-invest.export-max-operations-with-raw=5",
		"capital-tracker.t-invest.export-max-total-raw-bytes=200",
		"capital-tracker.time-zone=Europe/Helsinki"
})
class TInvestDiscoveryReliabilityIntegrationTest {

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
	private TInvestDiscoveryService discoveryService;
	@Autowired
	private TInvestInstrumentLinkService instrumentLinkService;
	@Autowired
	private TInvestDiscoveredInstrumentRepository instrumentRepository;
	@Autowired
	private JdbcTemplate jdbcTemplate;
	@Autowired
	private EntityManagerFactory entityManagerFactory;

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
	void localInstrumentNotFoundCompletesRun() {
		seedAccount("acc-nf");
		gateway.instrumentError("uid-missing", new DomainException(
				TInvestErrorCodes.INSTRUMENT_NOT_FOUND, "not found", HttpStatus.NOT_FOUND.value()));
		gateway.setOperations("acc-nf", List.of(
				FakeTInvestGateway.op("o1", "OPERATION_TYPE_BUY", Instant.parse("2025-06-01T10:00:00Z"),
						"uid-missing", money("-1"), BigDecimal.ONE, List.of()),
				FakeTInvestGateway.op("o2", "OPERATION_TYPE_INPUT", Instant.parse("2025-06-02T10:00:00Z"),
						null, money("5"), null, List.of())
		));
		DiscoveryRunResponse run = run("acc-nf");
		assertThat(run.status()).isEqualTo(DiscoveryRunStatus.COMPLETED);
		assertThat(run.operationsLoaded()).isEqualTo(2);
		var snap = instrumentRepository.findByDiscoveryRunIdAndInstrumentUid(run.id(), "uid-missing").orElseThrow();
		assertThat(snap.getFetchStatus()).isEqualTo(InstrumentFetchStatus.FAILED);
		assertThat(snap.getFetchErrorCode()).isEqualTo(TInvestErrorCodes.INSTRUMENT_NOT_FOUND);
	}

	@Test
	void invalidInstrumentResponseDoesNotDropOtherOps() {
		seedAccount("acc-inv");
		seedInstrument("uid-ok", "OK", "Ok");
		gateway.instrumentError("uid-bad", new DomainException(
				TInvestErrorCodes.INSTRUMENT_RESPONSE_INVALID, "bad body", 502));
		gateway.setOperations("acc-inv", List.of(
				FakeTInvestGateway.op("b1", "OPERATION_TYPE_BUY", Instant.parse("2025-06-01T10:00:00Z"),
						"uid-bad", money("-1"), BigDecimal.ONE, List.of()),
				FakeTInvestGateway.op("b2", "OPERATION_TYPE_BUY", Instant.parse("2025-06-02T10:00:00Z"),
						"uid-ok", money("-2"), BigDecimal.ONE, List.of())
		));
		DiscoveryRunResponse run = run("acc-inv");
		assertThat(run.status()).isEqualTo(DiscoveryRunStatus.COMPLETED);
		assertThat(run.operationsLoaded()).isEqualTo(2);
		assertThat(instrumentRepository.findByDiscoveryRunIdOrderByInstrumentUidAsc(run.id())).hasSize(2);
	}

	@Test
	void authenticationDuringGetInstrumentFailsRunWithoutPartialEvidence() {
		assertFatalInstrumentError(TInvestErrorCodes.T_INVEST_AUTHENTICATION_FAILED, 401);
	}

	@Test
	void permissionDeniedDuringGetInstrumentFailsRun() {
		assertFatalInstrumentError(TInvestErrorCodes.T_INVEST_PERMISSION_DENIED, 403);
	}

	@Test
	void rateLimitDuringGetInstrumentFailsRun() {
		assertFatalInstrumentError(TInvestErrorCodes.T_INVEST_RATE_LIMITED, 429);
	}

	@Test
	void timeoutDuringGetInstrumentFailsRun() {
		assertFatalInstrumentError(TInvestErrorCodes.T_INVEST_TIMEOUT, 504);
	}

	@Test
	void fatalInstrumentErrorHasNoActiveDbTransaction() {
		seedAccount("acc-tx-fatal");
		gateway.instrumentError("uid-f", new DomainException(
				TInvestErrorCodes.T_INVEST_AUTHENTICATION_FAILED, "auth", 401));
		gateway.setOperations("acc-tx-fatal", List.of(
				FakeTInvestGateway.op("x", "OPERATION_TYPE_BUY", Instant.parse("2025-06-01T10:00:00Z"),
						"uid-f", money("-1"), BigDecimal.ONE, List.of())
		));
		assertThatThrownBy(() -> run("acc-tx-fatal")).isInstanceOf(DomainException.class);
		assertThat(gateway.sawActiveTransactionDuringApiCall()).isFalse();
		assertThat(jdbcTemplate.queryForObject("select count(*) from t_invest_discovered_operation", Long.class)).isZero();
		assertThat(jdbcTemplate.queryForObject("select count(*) from t_invest_discovered_trade", Long.class)).isZero();
		assertThat(jdbcTemplate.queryForObject("select count(*) from t_invest_discovered_instrument", Long.class)).isZero();
		String code = jdbcTemplate.queryForObject(
				"select error_code from t_invest_discovery_run where status = 'FAILED'", String.class);
		assertThat(code).isEqualTo(TInvestErrorCodes.T_INVEST_AUTHENTICATION_FAILED);
	}

	@Test
	void unexpectedRuntimeExceptionBecomesInternalErrorAndHttp500() throws Exception {
		seedAccount("acc-boom");
		gateway.operationsError(new IllegalStateException("boom"));
		assertThatThrownBy(() -> run("acc-boom"))
				.isInstanceOf(DomainException.class)
				.satisfies(ex -> {
					DomainException de = (DomainException) ex;
					assertThat(de.getCode()).isEqualTo(TInvestErrorCodes.T_INVEST_DISCOVERY_INTERNAL_ERROR);
					assertThat(de.getHttpStatus()).isEqualTo(500);
				});
		String body = """
				{"externalAccountId":"acc-boom","from":"2025-01-01T00:00:00Z","to":"2025-12-31T23:59:59Z"}
				""";
		gateway.clear();
		seedAccount("acc-boom");
		gateway.operationsError(new IllegalStateException("boom"));
		MvcResult result = mockMvc.perform(post("/api/t-invest/discovery-runs")
						.contentType(MediaType.APPLICATION_JSON)
						.content(body))
				.andExpect(status().isInternalServerError())
				.andReturn();
		String response = result.getResponse().getContentAsString();
		assertThat(response).contains(TInvestErrorCodes.T_INVEST_DISCOVERY_INTERNAL_ERROR);
		assertThat(response).doesNotContain("IllegalStateException");
		assertThat(response).doesNotContain("boom");
	}

	@Test
	void linkingBatchLoadsTradesAndUpdatesAllRuns() throws Exception {
		seedAccount("acc-n1");
		seedInstrument("uid-n1", "N1", "N1");
		List<com.evinfraspace.CapitalTracker.tinvest.domain.TInvestOperationData> ops = new ArrayList<>();
		for (int i = 0; i < 25; i++) {
			ops.add(FakeTInvestGateway.op("n-" + i, "OPERATION_TYPE_BUY", Instant.parse("2025-06-01T10:00:00Z"),
					"uid-n1", money("-1"), BigDecimal.ONE,
					List.of(new TInvestTradeData("t-" + i, Instant.parse("2025-06-01T10:00:00Z"), BigDecimal.ONE,
							new TInvestMoneyAmount(BigDecimal.ONE, "rub")))));
		}
		gateway.setOperations("acc-n1", ops);
		DiscoveryRunResponse run1 = run("acc-n1");
		DiscoveryRunResponse run2 = run("acc-n1");
		UUID instrumentId = createInstrument("N1T", "N1 Name", "STOCK", "RUB");

		SessionFactory sf = entityManagerFactory.unwrap(SessionFactory.class);
		Statistics stats = sf.getStatistics();
		stats.setStatisticsEnabled(true);
		stats.clear();

		int apiBefore = gateway.instrumentFetchCount() + gateway.operationsFetchCount();
		InstrumentLinkReclassifyResponse response = instrumentLinkService.linkAndReclassify(
				new LinkInstrumentRequest("uid-n1", instrumentId, null, null, null, null, run1.id())
		).reclassify();
		assertThat(gateway.instrumentFetchCount() + gateway.operationsFetchCount()).isEqualTo(apiBefore);

		long prepareCount = stats.getPrepareStatementCount();
		// N+1 would issue one trade SELECT per operation (50). Batch path stays well below that.
		assertThat(prepareCount).isLessThan(50);

		assertThat(response.updatedRuns()).hasSize(2);
		assertThat(response.updatedRuns().get(0).runId()).isIn(run1.id(), run2.id());
		assertThat(response.updatedRuns()).extracting(InstrumentLinkReclassifyResponse.UpdatedRunSummary::runId)
				.containsExactlyInAnyOrder(run1.id(), run2.id());
		assertThat(response.requestedRun()).isNotNull();
		assertThat(response.requestedRun().id()).isEqualTo(run1.id());
		assertThat(response.reclassifiedOperations()).isEqualTo(50);
		assertThat(response.updatedSnapshots()).isEqualTo(2);
		assertThat(discoveryService.getRun(run1.id()).mappedOperations()).isEqualTo(25);
		assertThat(discoveryService.getRun(run2.id()).mappedOperations()).isEqualTo(25);

		InstrumentLinkReclassifyResponse second = instrumentLinkService.linkAndReclassify(
				new LinkInstrumentRequest("uid-n1", instrumentId, null, null, null, null, run1.id())
		).reclassify();
		assertThat(second.reclassifiedOperations()).isZero();

		mockMvc.perform(post("/api/t-invest/instrument-links")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"instrumentUid":"uid-n1","instrumentId":"%s","requestedRunId":"%s"}
								""".formatted(instrumentId, run1.id())))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.updatedRuns.length()").value(2))
				.andExpect(jsonPath("$.source").value("T_INVESTMENTS"))
				.andExpect(jsonPath("$.identifierType").value("INSTRUMENT_UID"));
	}

	@Test
	void linkingResponseOrderIsDeterministic() throws Exception {
		seedAccount("acc-ord");
		seedInstrument("uid-ord", "ORD", "ORD");
		gateway.setOperations("acc-ord", List.of(
				FakeTInvestGateway.op("o1", "OPERATION_TYPE_BUY", Instant.parse("2025-06-01T10:00:00Z"),
						"uid-ord", money("-1"), BigDecimal.ONE, List.of())
		));
		DiscoveryRunResponse older = run("acc-ord");
		DiscoveryRunResponse newer = run("acc-ord");
		jdbcTemplate.update(
				"UPDATE t_invest_discovery_run SET created_at = ? WHERE id = ?",
				java.sql.Timestamp.from(Instant.parse("2025-01-01T00:00:00Z")),
				older.id()
		);
		jdbcTemplate.update(
				"UPDATE t_invest_discovery_run SET created_at = ? WHERE id = ?",
				java.sql.Timestamp.from(Instant.parse("2025-06-01T00:00:00Z")),
				newer.id()
		);
		UUID instrumentId = createInstrument("ORDT", "Ord", "STOCK", "RUB");
		InstrumentLinkReclassifyResponse response = instrumentLinkService.linkAndReclassify(
				new LinkInstrumentRequest("uid-ord", instrumentId, null, null, null, null, null)
		).reclassify();
		assertThat(response.updatedRuns().get(0).runId()).isEqualTo(newer.id());
		assertThat(response.updatedRuns().get(1).runId()).isEqualTo(older.id());
	}

	@Test
	void exportRawPayloadLimitsReturn413() throws Exception {
		seedAccount("acc-exp");
		seedInstrument("uid-exp", "E", "E");
		List<com.evinfraspace.CapitalTracker.tinvest.domain.TInvestOperationData> ops = new ArrayList<>();
		for (int i = 0; i < 6; i++) {
			ops.add(FakeTInvestGateway.op("e-" + i, "OPERATION_TYPE_INPUT", Instant.parse("2025-06-01T10:00:00Z"),
					null, money("1"), null, List.of()));
		}
		gateway.setOperations("acc-exp", ops);
		DiscoveryRunResponse run = run("acc-exp");
		mockMvc.perform(get("/api/t-invest/discovery-runs/{id}/export", run.id())
						.param("includeRawPayload", "false"))
				.andExpect(status().isOk());
		mockMvc.perform(get("/api/t-invest/discovery-runs/{id}/export", run.id())
						.param("includeRawPayload", "true"))
				.andExpect(status().isPayloadTooLarge())
				.andExpect(jsonPath("$.code").value(TInvestErrorCodes.T_INVEST_EXPORT_LIMIT_EXCEEDED));
	}

	@Test
	void exportByteLimitExceeded() {
		seedAccount("acc-bytes");
		String huge = "{\"id\":\"x\",\"pad\":\"" + "a".repeat(180) + "\"}";
		gateway.setOperations("acc-bytes", List.of(
				new com.evinfraspace.CapitalTracker.tinvest.domain.TInvestOperationData(
						null, "b1", null, "OPERATION_TYPE_INPUT", null, "OPERATION_STATE_EXECUTED", null,
						Instant.parse("2025-06-01T10:00:00Z"), null, null, null, null, null,
						money("1"), null, null, null, null, null, List.of(), 0, huge, false
				),
				new com.evinfraspace.CapitalTracker.tinvest.domain.TInvestOperationData(
						null, "b2", null, "OPERATION_TYPE_INPUT", null, "OPERATION_STATE_EXECUTED", null,
						Instant.parse("2025-06-02T10:00:00Z"), null, null, null, null, null,
						money("2"), null, null, null, null, null, List.of(), 0, huge, false
				)
		));
		gateway.addAccount(new TInvestAccountData(
				"acc-bytes", "Account", "ACCOUNT_TYPE_TINKOFF", "ACCOUNT_STATUS_OPEN",
				Instant.parse("2020-01-01T00:00:00Z"), null, true, "ACCOUNT_ACCESS_LEVEL_READ_ONLY"
		));
		DiscoveryRunResponse run = run("acc-bytes");
		assertThatThrownBy(() -> discoveryService.export(run.id(), true))
				.isInstanceOf(DomainException.class)
				.satisfies(ex -> assertThat(((DomainException) ex).getCode())
						.isEqualTo(TInvestErrorCodes.T_INVEST_EXPORT_LIMIT_EXCEEDED));
		List<?> ok = discoveryService.export(run.id(), false);
		assertThat(ok).isNotEmpty();
		String exportJson = ok.toString();
		assertThat(exportJson).doesNotContain("test-token-not-real");
	}

	@Test
	void invalidRangeDoesNotCallGateway() {
		seedAccount("acc-range2");
		int before = gateway.operationsFetchCount();
		assertThatThrownBy(() -> discoveryService.runDiscovery(new CreateDiscoveryRunRequest(
				"acc-range2", null,
				Instant.parse("2025-06-02T00:00:00Z"),
				Instant.parse("2025-06-01T00:00:00Z")
		))).isInstanceOf(DomainException.class);
		assertThat(gateway.operationsFetchCount()).isEqualTo(before);
	}

	@Test
	void halfOpenRangePassedThroughToFakeGateway() {
		seedAccount("acc-half");
		gateway.setOperations("acc-half", List.of());
		Instant from = Instant.parse("2025-06-01T00:00:00Z");
		Instant to = Instant.parse("2025-06-02T00:00:00Z");
		discoveryService.runDiscovery(new CreateDiscoveryRunRequest("acc-half", null, from, to));
		assertThat(gateway.lastFromInclusive()).isEqualTo(from);
		assertThat(gateway.lastToExclusive()).isEqualTo(to);
	}

	private void assertFatalInstrumentError(String code, int httpStatus) {
		String account = "acc-" + code.hashCode();
		seedAccount(account);
		gateway.instrumentError("uid-fatal", new DomainException(code, "fatal", httpStatus));
		gateway.setOperations(account, List.of(
				FakeTInvestGateway.op("f1", "OPERATION_TYPE_BUY", Instant.parse("2025-06-01T10:00:00Z"),
						"uid-fatal", money("-1"), BigDecimal.ONE, List.of()),
				FakeTInvestGateway.op("f2", "OPERATION_TYPE_INPUT", Instant.parse("2025-06-02T10:00:00Z"),
						null, money("5"), null, List.of())
		));
		assertThatThrownBy(() -> run(account))
				.isInstanceOf(DomainException.class)
				.satisfies(ex -> assertThat(((DomainException) ex).getCode()).isEqualTo(code));
		assertThat(jdbcTemplate.queryForObject("select count(*) from t_invest_discovered_operation", Long.class)).isZero();
		assertThat(jdbcTemplate.queryForObject("select count(*) from t_invest_discovered_instrument", Long.class)).isZero();
		assertThat(jdbcTemplate.queryForObject(
				"select count(*) from t_invest_discovery_run where status = 'FAILED' and error_code = ?",
				Long.class, code)).isEqualTo(1);
	}

	private DiscoveryRunResponse run(String account) {
		return discoveryService.runDiscovery(new CreateDiscoveryRunRequest(
				account, null,
				Instant.parse("2025-01-01T00:00:00Z"),
				Instant.parse("2025-12-31T23:59:59Z")
		));
	}

	private void seedAccount(String id) {
		gateway.addAccount(new TInvestAccountData(
				id, "Account " + id, "ACCOUNT_TYPE_TINKOFF", "ACCOUNT_STATUS_OPEN",
				Instant.parse("2020-01-01T00:00:00Z"), null, true, "ACCOUNT_ACCESS_LEVEL_READ_ONLY"
		));
	}

	private void seedInstrument(String uid, String ticker, String name) {
		gateway.addInstrument(new TInvestInstrumentData(
				uid, "pos-" + uid, "FIGI-" + uid, ticker, "TQBR", name, "share", "rub", 1, true,
				"SECURITY_TRADING_STATUS_NORMAL_TRADING"
		));
	}

	private static TInvestMoneyAmount money(String value) {
		return new TInvestMoneyAmount(new BigDecimal(value), "rub");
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
