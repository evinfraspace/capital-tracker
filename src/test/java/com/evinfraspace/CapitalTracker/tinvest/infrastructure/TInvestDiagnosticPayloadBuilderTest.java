package com.evinfraspace.CapitalTracker.tinvest.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.evinfraspace.CapitalTracker.tinvest.domain.TInvestMoneyAmount;
import com.evinfraspace.CapitalTracker.tinvest.domain.TInvestTradeData;
import com.evinfraspace.CapitalTracker.tinvest.infrastructure.TInvestDiagnosticPayloadBuilder.TInvestDiagnosticPayload;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

class TInvestDiagnosticPayloadBuilderTest {

	private final ObjectMapper objectMapper = JsonMapper.builder().build();

	@Test
	void payloadWithQuotesAndNewlinesIsValidJson() throws Exception {
		var builder = new TInvestDiagnosticPayloadBuilder(objectMapper, 8192);
		var result = builder.build(payload("id\"\\x", "line1\nline2\twith\ttabs", List.of()));
		JsonNode tree = objectMapper.readTree(result.json());
		assertThat(tree.get("apiOperationId").asText()).isEqualTo("id\"\\x");
		assertThat(tree.get("description").asText()).isEqualTo("line1\nline2\twith\ttabs");
		assertThat(result.truncated()).isFalse();
	}

	@Test
	void payloadWithUnicodeIsValidJson() throws Exception {
		var builder = new TInvestDiagnosticPayloadBuilder(objectMapper, 8192);
		var result = builder.build(payload("op-1", "Дивиденд «Сбер» — €100", List.of()));
		JsonNode tree = objectMapper.readTree(result.json());
		assertThat(tree.get("description").asText()).contains("€");
		assertThat(tree.get("description").asText()).contains("Сбер");
	}

	@Test
	void largeTradeListIsStructurallyTruncated() throws Exception {
		List<TInvestTradeData> trades = new ArrayList<>();
		for (int i = 0; i < 100; i++) {
			trades.add(new TInvestTradeData(
					"tn-" + i,
					Instant.parse("2025-06-01T10:00:00Z"),
					BigDecimal.ONE,
					new TInvestMoneyAmount(BigDecimal.TEN, "rub")
			));
		}
		var builder = new TInvestDiagnosticPayloadBuilder(objectMapper, 1500);
		var result = builder.build(payload("big", "desc", trades));
		assertThat(result.truncated()).isTrue();
		JsonNode tree = objectMapper.readTree(result.json());
		assertThat(tree.get("truncated").asBoolean()).isTrue();
		assertThat(tree.get("originalTradeCount").asInt()).isEqualTo(100);
		assertThat(tree.get("includedTradeCount").asInt()).isLessThan(100);
		assertThat(tree.get("trades").size()).isEqualTo(tree.get("includedTradeCount").asInt());
		assertThat(result.json()).doesNotContain("token");
		assertThat(result.json()).doesNotContain("Authorization");
	}

	@Test
	void truncatedPayloadReadableByObjectMapper() throws Exception {
		List<TInvestTradeData> trades = new ArrayList<>();
		for (int i = 0; i < 80; i++) {
			trades.add(new TInvestTradeData("n" + i, Instant.parse("2025-01-01T00:00:00Z"), BigDecimal.ONE, null));
		}
		var builder = new TInvestDiagnosticPayloadBuilder(objectMapper, 800);
		String json = builder.build(payload("x", "y", trades)).json();
		assertThat(objectMapper.readTree(json).isObject()).isTrue();
	}

	private static TInvestDiagnosticPayload payload(String id, String description, List<TInvestTradeData> trades) {
		return new TInvestDiagnosticPayload(
				id, null, "OPERATION_TYPE_BUY", 15, "OPERATION_STATE_EXECUTED", description,
				"2025-06-01T10:00:00Z", "uid-1", null, null, "SBER", "TQBR",
				TInvestDiagnosticPayload.moneyMap(new TInvestMoneyAmount(new BigDecimal("-10"), "rub")),
				null, null, null, 1L, 1L, trades, 0
		);
	}
}
