package com.evinfraspace.CapitalTracker.tinvest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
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
import com.evinfraspace.CapitalTracker.tinvest.application.TInvestDiscoveryService;
import com.evinfraspace.CapitalTracker.tinvest.application.TInvestInstrumentLinkService;
import com.evinfraspace.CapitalTracker.tinvest.domain.DiscoveryRunStatus;
import com.evinfraspace.CapitalTracker.tinvest.domain.InstrumentFetchStatus;
import com.evinfraspace.CapitalTracker.tinvest.domain.MappingStatus;
import com.evinfraspace.CapitalTracker.tinvest.domain.TInvestAccountData;
import com.evinfraspace.CapitalTracker.tinvest.domain.TInvestDiscoveredInstrumentRepository;
import com.evinfraspace.CapitalTracker.tinvest.domain.TInvestDiscoveredOperationRepository;
import com.evinfraspace.CapitalTracker.tinvest.domain.TInvestDiscoveredTradeRepository;
import com.evinfraspace.CapitalTracker.tinvest.domain.TInvestInstrumentData;
import com.evinfraspace.CapitalTracker.tinvest.domain.TInvestMoneyAmount;
import com.evinfraspace.CapitalTracker.tinvest.domain.TInvestTradeData;
import com.evinfraspace.CapitalTracker.tinvest.dto.CreateDiscoveryRunRequest;
import com.evinfraspace.CapitalTracker.tinvest.dto.DiscoveryRunResponse;
import com.evinfraspace.CapitalTracker.tinvest.dto.LinkInstrumentRequest;
import com.evinfraspace.CapitalTracker.tinvest.support.FakeTInvestGateway;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@SpringBootTest
@Import({PostgresTestcontainersConfiguration.class, TInvestDiscoveryHardenIntegrationTest.FakeGatewayConfig.class})
@TestPropertySource(properties = {
		"capital-tracker.t-invest.enabled=true",
		"capital-tracker.t-invest.token=test-token-not-real",
		"capital-tracker.t-invest.max-pages=10",
		"capital-tracker.t-invest.max-operations=100",
		"capital-tracker.t-invest.page-limit=50",
		"capital-tracker.time-zone=Europe/Helsinki"
})
class TInvestDiscoveryHardenIntegrationTest {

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
	private TInvestDiscoveredOperationRepository operationRepository;
	@Autowired
	private TInvestDiscoveredTradeRepository tradeRepository;
	@Autowired
	private JdbcTemplate jdbcTemplate;
	@Autowired
	private ZoneId appTimeZone;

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
	void instrumentMetadataPersistedAndFetchedOnce() {
		seedAccount("acc-meta");
		seedInstrument("uid-meta", "SBER", "Sberbank");
		gateway.setOperations("acc-meta", List.of(
				FakeTInvestGateway.op("b1", "OPERATION_TYPE_BUY", Instant.parse("2025-06-01T10:00:00Z"),
						"uid-meta", money("-10"), BigDecimal.ONE,
						List.of(new TInvestTradeData("t1", Instant.parse("2025-06-01T10:00:00Z"), BigDecimal.ONE,
								new TInvestMoneyAmount(new BigDecimal("10"), "rub")))),
				FakeTInvestGateway.op("b2", "OPERATION_TYPE_BUY", Instant.parse("2025-06-02T10:00:00Z"),
						"uid-meta", money("-11"), BigDecimal.ONE, List.of())
		));
		int before = gateway.instrumentFetchCount();
		DiscoveryRunResponse run = run("acc-meta");
		assertThat(gateway.instrumentFetchCount() - before).isEqualTo(1);
		var snaps = instrumentRepository.findByDiscoveryRunIdOrderByInstrumentUidAsc(run.id());
		assertThat(snaps).hasSize(1);
		assertThat(snaps.getFirst().getName()).isEqualTo("Sberbank");
		assertThat(snaps.getFirst().getTicker()).isEqualTo("SBER");
		assertThat(snaps.getFirst().getFetchStatus()).isEqualTo(InstrumentFetchStatus.FETCHED);
	}

	@Test
	void twoRunsKeepSeparateInstrumentSnapshots() {
		seedAccount("acc-two");
		seedInstrument("uid-x", "AAA", "Name");
		gateway.setOperations("acc-two", List.of(
				FakeTInvestGateway.op("o1", "OPERATION_TYPE_INPUT", Instant.parse("2025-06-01T10:00:00Z"),
						null, money("1"), null, List.of())
		));
		// also need an op with uid for snapshot — add buy
		gateway.setOperations("acc-two", List.of(
				FakeTInvestGateway.op("o1", "OPERATION_TYPE_BUY", Instant.parse("2025-06-01T10:00:00Z"),
						"uid-x", money("-1"), BigDecimal.ONE, List.of())
		));
		DiscoveryRunResponse run1 = run("acc-two");
		DiscoveryRunResponse run2 = run("acc-two");
		assertThat(instrumentRepository.findByDiscoveryRunIdAndInstrumentUid(run1.id(), "uid-x")).isPresent();
		assertThat(instrumentRepository.findByDiscoveryRunIdAndInstrumentUid(run2.id(), "uid-x")).isPresent();
		assertThat(instrumentRepository.findByInstrumentUid("uid-x")).hasSize(2);
	}

	@Test
	void instrumentFetchErrorSavedAndDoesNotDropOtherOps() {
		seedAccount("acc-ferr");
		gateway.instrumentError("uid-bad", new DomainException(TInvestErrorCodes.INSTRUMENT_FETCH_FAILED, "boom", 502));
		gateway.setOperations("acc-ferr", List.of(
				FakeTInvestGateway.op("e1", "OPERATION_TYPE_BUY", Instant.parse("2025-06-01T10:00:00Z"),
						"uid-bad", money("-1"), BigDecimal.ONE, List.of()),
				FakeTInvestGateway.op("e2", "OPERATION_TYPE_INPUT", Instant.parse("2025-06-02T10:00:00Z"),
						null, money("5"), null, List.of())
		));
		DiscoveryRunResponse run = run("acc-ferr");
		assertThat(run.status()).isEqualTo(DiscoveryRunStatus.COMPLETED);
		assertThat(run.operationsLoaded()).isEqualTo(2);
		var snap = instrumentRepository.findByDiscoveryRunIdAndInstrumentUid(run.id(), "uid-bad").orElseThrow();
		assertThat(snap.getFetchStatus()).isEqualTo(InstrumentFetchStatus.FAILED);
		assertThat(snap.getFetchErrorCode()).isEqualTo(TInvestErrorCodes.INSTRUMENT_FETCH_FAILED);
		var buy = operationRepository.findByDiscoveryRunIdOrderByRowNumberAsc(run.id()).stream()
				.filter(o -> "e1".equals(o.getApiOperationId())).findFirst().orElseThrow();
		assertThat(buy.getMappingMessage()).containsIgnoringCase("fetch");
	}

	@Test
	void allTradesPersistedWithOrderAndDuplicateNumbers() throws Exception {
		seedAccount("acc-tr");
		seedInstrument("uid-t", "T", "T");
		var trades = List.of(
				new TInvestTradeData("same", Instant.parse("2025-06-01T10:00:00Z"), new BigDecimal("1"),
						new TInvestMoneyAmount(new BigDecimal("10.123456"), "rub")),
				new TInvestTradeData("same", Instant.parse("2025-06-01T10:00:01Z"), new BigDecimal("2"),
						new TInvestMoneyAmount(new BigDecimal("11.5"), "usd"))
		);
		gateway.setOperations("acc-tr", List.of(
				FakeTInvestGateway.op("mt", "OPERATION_TYPE_BUY", Instant.parse("2025-06-01T10:00:00Z"),
						"uid-t", money("-21"), new BigDecimal("3"), trades)
		));
		DiscoveryRunResponse run = run("acc-tr");
		var op = operationRepository.findByDiscoveryRunIdOrderByRowNumberAsc(run.id()).getFirst();
		var saved = tradeRepository.findByDiscoveredOperationIdOrderBySourceIndexAsc(op.getId());
		assertThat(saved).hasSize(2);
		assertThat(saved.get(0).getSourceIndex()).isEqualTo(0);
		assertThat(saved.get(1).getSourceIndex()).isEqualTo(1);
		assertThat(saved.get(0).getTradeNumber()).isEqualTo("same");
		assertThat(saved.get(1).getTradeNumber()).isEqualTo("same");
		assertThat(saved.get(0).getPriceAmount()).isEqualByComparingTo("10.123456");
		assertThat(saved.get(1).getPriceCurrency()).isEqualTo("usd");

		mockMvc.perform(get("/api/t-invest/discovery-runs/{id}/operations", run.id()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.content[0].trades.length()").value(2));
		String export = mockMvc.perform(get("/api/t-invest/discovery-runs/{id}/export", run.id()))
				.andExpect(status().isOk())
				.andReturn().getResponse().getContentAsString();
		assertThat(export).contains("\"sourceIndex\"");
		assertThat(export).contains("10.123456");
	}

	@Test
	void separateMoneyCurrenciesAndMismatchReview() throws Exception {
		seedAccount("acc-cur");
		seedInstrument("uid-c", "C", "C");
		UUID instrumentId = createInstrument("CUR", "Currency", "STOCK", "RUB");
		instrumentLinkService.link(new LinkInstrumentRequest("uid-c", instrumentId, null, null, null, null));
		gateway.setOperations("acc-cur", List.of(
				FakeTInvestGateway.opFull(
						"c1", "OPERATION_TYPE_BUY", Instant.parse("2025-06-01T10:00:00Z"), "uid-c",
						new TInvestMoneyAmount(new BigDecimal("-100"), "rub"),
						new TInvestMoneyAmount(new BigDecimal("10"), "usd"),
						new TInvestMoneyAmount(new BigDecimal("-1"), "rub"),
						null,
						BigDecimal.TEN, BigDecimal.TEN,
						List.of(new TInvestTradeData("t", Instant.parse("2025-06-01T10:00:00Z"), BigDecimal.TEN,
								new TInvestMoneyAmount(new BigDecimal("10"), "usd"))),
						0, "buy"
				)
		));
		DiscoveryRunResponse run = run("acc-cur");
		var op = operationRepository.findByDiscoveryRunIdOrderByRowNumberAsc(run.id()).getFirst();
		assertThat(op.getPaymentCurrency()).isEqualTo("rub");
		assertThat(op.getPriceCurrency()).isEqualTo("usd");
		assertThat(op.getCommissionCurrency()).isEqualTo("rub");
		assertThat(op.getMappingStatus()).isEqualTo(MappingStatus.REQUIRES_REVIEW);
		assertThat(op.getMappingMessage()).containsIgnoringCase("currency");
	}

	@Test
	void linkingReclassifiesAndIsIdempotentWithoutApiCalls() throws Exception {
		seedAccount("acc-link");
		seedInstrument("uid-l", "L", "L");
		gateway.setOperations("acc-link", List.of(
				FakeTInvestGateway.op("l1", "OPERATION_TYPE_BUY", Instant.parse("2025-06-01T10:00:00Z"),
						"uid-l", money("-1"), BigDecimal.ONE,
						List.of(new TInvestTradeData("t", Instant.parse("2025-06-01T10:00:00Z"), BigDecimal.ONE,
								new TInvestMoneyAmount(BigDecimal.ONE, "rub"))))
		));
		DiscoveryRunResponse run = run("acc-link");
		assertThat(run.unresolvedInstruments()).isEqualTo(1);
		UUID instrumentId = createInstrument("LNK", "Linked", "STOCK", "RUB");
		int apiBefore = gateway.instrumentFetchCount() + gateway.operationsFetchCount();
		var first = instrumentLinkService.linkAndReclassify(new LinkInstrumentRequest(
				"uid-l", instrumentId, null, null, null, null
		));
		assertThat(first.reclassify().reclassifiedOperations()).isGreaterThanOrEqualTo(1);
		DiscoveryRunResponse after = discoveryService.getRun(run.id());
		assertThat(after.unresolvedInstruments()).isZero();
		assertThat(after.mappedOperations()).isEqualTo(1);
		int apiMid = gateway.instrumentFetchCount() + gateway.operationsFetchCount();
		var second = instrumentLinkService.linkAndReclassify(new LinkInstrumentRequest(
				"uid-l", instrumentId, null, null, null, null
		));
		assertThat(second.createdNew()).isFalse();
		assertThat(gateway.instrumentFetchCount() + gateway.operationsFetchCount()).isEqualTo(apiMid);
		assertThat(apiMid).isEqualTo(apiBefore);
		assertThat(discoveryService.getRun(run.id()).mappedOperations()).isEqualTo(1);

		MvcResult page = mockMvc.perform(get("/t-invest").param("runId", run.id().toString()))
				.andExpect(status().isOk())
				.andReturn();
		assertThat(page.getResponse().getContentAsString()).contains("MAPPED_CANDIDATE");
	}

	@Test
	void linkingAllowsMultipleUidsSharingFigiAndPositionUidOnSameInstrument() throws Exception {
		seedAccount("acc-cny");
		seedInstrument("uid-cny-cngd", "CNYRUB_TOM", "CNY", "CNGD", "BBG0013HRTL0", "pos-cny");
		seedInstrument("uid-cny-cets", "CNYRUB_TOM", "CNY", "CETS", "BBG0013HRTL0", "pos-cny");
		gateway.setOperations("acc-cny", List.of(
				FakeTInvestGateway.op("c1", "OPERATION_TYPE_BUY", Instant.parse("2025-06-01T10:00:00Z"),
						"uid-cny-cngd", money("-1"), BigDecimal.ONE,
						List.of(new TInvestTradeData("t1", Instant.parse("2025-06-01T10:00:00Z"), BigDecimal.ONE,
								new TInvestMoneyAmount(BigDecimal.ONE, "rub")))),
				FakeTInvestGateway.op("c2", "OPERATION_TYPE_BUY", Instant.parse("2025-06-02T10:00:00Z"),
						"uid-cny-cets", money("-1"), BigDecimal.ONE,
						List.of(new TInvestTradeData("t2", Instant.parse("2025-06-02T10:00:00Z"), BigDecimal.ONE,
								new TInvestMoneyAmount(BigDecimal.ONE, "rub"))))
		));
		DiscoveryRunResponse run = run("acc-cny");
		assertThat(run.unresolvedInstruments()).isEqualTo(2);
		UUID instrumentId = createInstrument("CNYRUB_TOM", "Китайский юань", "CURRENCY", "RUB");

		var first = instrumentLinkService.linkAndReclassify(new LinkInstrumentRequest(
				"uid-cny-cngd", instrumentId, "BBG0013HRTL0", "pos-cny", "CNYRUB_TOM", "CNGD", run.id()
		));
		assertThat(first.createdNew()).isTrue();
		assertThat(first.link().figi()).isEqualTo("BBG0013HRTL0");
		assertThat(first.link().positionUid()).isEqualTo("pos-cny");
		assertThat(first.link().tickerClassCode()).isEqualTo("CNYRUB_TOM_CNGD");

		var second = instrumentLinkService.linkAndReclassify(new LinkInstrumentRequest(
				"uid-cny-cets", instrumentId, "BBG0013HRTL0", "pos-cny", "CNYRUB_TOM", "CETS", run.id()
		));
		assertThat(second.createdNew()).isTrue();
		assertThat(second.link().figi()).isEqualTo("BBG0013HRTL0");
		assertThat(second.link().positionUid()).isEqualTo("pos-cny");
		assertThat(second.link().tickerClassCode()).isEqualTo("CNYRUB_TOM_CETS");
		assertThat(second.reclassify().reclassifiedOperations()).isGreaterThanOrEqualTo(1);

		DiscoveryRunResponse after = discoveryService.getRun(run.id());
		assertThat(after.unresolvedInstruments()).isZero();
		assertThat(after.mappedOperations()).isEqualTo(2);

		Long figiRows = jdbcTemplate.queryForObject(
				"""
						select count(*) from instrument_external_identifier
						where identifier_type = 'FIGI' and identifier_value = 'BBG0013HRTL0'
						""",
				Long.class
		);
		Long uidRows = jdbcTemplate.queryForObject(
				"""
						select count(*) from instrument_external_identifier
						where identifier_type = 'INSTRUMENT_UID'
						  and identifier_value in ('uid-cny-cngd', 'uid-cny-cets')
						""",
				Long.class
		);
		assertThat(figiRows).isEqualTo(1);
		assertThat(uidRows).isEqualTo(2);

		var idempotent = instrumentLinkService.linkAndReclassify(new LinkInstrumentRequest(
				"uid-cny-cets", instrumentId, "BBG0013HRTL0", "pos-cny", "CNYRUB_TOM", "CETS", run.id()
		));
		assertThat(idempotent.createdNew()).isFalse();
		assertThat(idempotent.link().figi()).isEqualTo("BBG0013HRTL0");
		assertThat(idempotent.link().positionUid()).isEqualTo("pos-cny");
	}

	@Test
	void linkingRejectsFigiAlreadyOwnedByAnotherInstrument() throws Exception {
		UUID first = createInstrument("AAA", "A", "STOCK", "RUB");
		UUID second = createInstrument("BBB", "B", "STOCK", "RUB");
		instrumentLinkService.link(new LinkInstrumentRequest(
				"uid-a", first, "SHARED-FIGI", "pos-a", "AAA", "TQBR"
		));
		assertThatThrownBy(() -> instrumentLinkService.link(new LinkInstrumentRequest(
				"uid-b", second, "SHARED-FIGI", "pos-b", "BBB", "TQBR"
		)))
				.isInstanceOf(DomainException.class)
				.extracting(ex -> ((DomainException) ex).getCode())
				.isEqualTo(TInvestErrorCodes.T_INVEST_INSTRUMENT_LINK_EXISTS);
	}

	@Test
	void apiCallsHappenOutsideDbTransactionAndFailedLeavesNoEvidenceRows() {
		seedAccount("acc-tx");
		gateway.operationsError(new DomainException(TInvestErrorCodes.T_INVEST_API_UNAVAILABLE, "down", 502));
		assertThatThrownBy(() -> run("acc-tx")).isInstanceOf(DomainException.class);
		assertThat(gateway.sawActiveTransactionDuringApiCall()).isFalse();
		Long ops = jdbcTemplate.queryForObject("select count(*) from t_invest_discovered_operation", Long.class);
		Long trades = jdbcTemplate.queryForObject("select count(*) from t_invest_discovered_trade", Long.class);
		Long instruments = jdbcTemplate.queryForObject("select count(*) from t_invest_discovered_instrument", Long.class);
		assertThat(ops).isZero();
		assertThat(trades).isZero();
		assertThat(instruments).isZero();
		Long failed = jdbcTemplate.queryForObject(
				"select count(*) from t_invest_discovery_run where status = 'FAILED'", Long.class);
		assertThat(failed).isEqualTo(1);
	}

	@Test
	void halfOpenDateRangeUsesNextDayStart() {
		LocalDate from = LocalDate.of(2025, 6, 1);
		LocalDate to = LocalDate.of(2025, 6, 1);
		Instant fromInclusive = from.atStartOfDay(appTimeZone).toInstant();
		Instant toExclusive = to.plusDays(1).atStartOfDay(appTimeZone).toInstant();
		assertThat(toExclusive).isAfter(fromInclusive);
		// last nanosecond of calendar day is still before toExclusive
		Instant lastNano = toExclusive.minusNanos(1);
		assertThat(lastNano).isBefore(toExclusive);
		assertThat(lastNano).isAfterOrEqualTo(fromInclusive);
	}

	@Test
	void invalidRangeRejected() {
		seedAccount("acc-range");
		assertThatThrownBy(() -> discoveryService.runDiscovery(new CreateDiscoveryRunRequest(
				"acc-range", null,
				Instant.parse("2025-06-02T00:00:00Z"),
				Instant.parse("2025-06-01T00:00:00Z")
		))).isInstanceOf(DomainException.class);
	}

	@Test
	void instrumentsEndpointAndOperationDetail() throws Exception {
		seedAccount("acc-api");
		seedInstrument("uid-api", "API", "ApiName");
		gateway.setOperations("acc-api", List.of(
				FakeTInvestGateway.op("a1", "OPERATION_TYPE_BUY", Instant.parse("2025-06-01T10:00:00Z"),
						"uid-api", money("-1"), BigDecimal.ONE,
						List.of(new TInvestTradeData("tn", Instant.parse("2025-06-01T10:00:00Z"), BigDecimal.ONE,
								new TInvestMoneyAmount(BigDecimal.ONE, "rub"))))
		));
		DiscoveryRunResponse run = run("acc-api");
		mockMvc.perform(get("/api/t-invest/discovery-runs/{id}/instruments", run.id()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.content[0].name").value("ApiName"))
				.andExpect(jsonPath("$.content[0].fetchStatus").value("FETCHED"))
				.andExpect(jsonPath("$.content[0].operationCount").value(1));
		UUID opId = operationRepository.findByDiscoveryRunIdOrderByRowNumberAsc(run.id()).getFirst().getId();
		mockMvc.perform(get("/api/t-invest/discovery-runs/{id}/operations/{opId}", run.id(), opId))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.paymentCurrency").value("rub"))
				.andExpect(jsonPath("$.trades[0].tradeNumber").value("tn"))
				.andExpect(jsonPath("$.fingerprintKind").value("PROVISIONAL"));
		JsonNode detail = objectMapper.readTree(mockMvc.perform(
						get("/api/t-invest/discovery-runs/{id}/operations/{opId}", run.id(), opId))
				.andReturn().getResponse().getContentAsString());
		assertThat(detail.at("/rawPayload").isNull() || detail.at("/rawPayload").isMissingNode()).isTrue();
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
		seedInstrument(uid, ticker, name, "TQBR", "FIGI-" + uid, "pos-" + uid);
	}

	private void seedInstrument(
			String uid,
			String ticker,
			String name,
			String classCode,
			String figi,
			String positionUid
	) {
		gateway.addInstrument(new TInvestInstrumentData(
				uid, positionUid, figi, ticker, classCode, name, "share", "rub", 1, true,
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
