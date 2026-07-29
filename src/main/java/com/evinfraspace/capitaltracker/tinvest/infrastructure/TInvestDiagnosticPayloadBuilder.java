package com.evinfraspace.CapitalTracker.tinvest.infrastructure;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.evinfraspace.CapitalTracker.tinvest.domain.TInvestMoneyAmount;
import com.evinfraspace.CapitalTracker.tinvest.domain.TInvestTradeData;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

/**
 * Builds valid diagnostic JSON via Jackson. Never truncates mid-string —
 * if the full payload exceeds the limit, a separate shortened structured payload is serialized.
 * Token / authorization metadata must never be included by callers.
 */
public final class TInvestDiagnosticPayloadBuilder {

	private final ObjectMapper objectMapper;
	private final int maxRawPayloadLength;

	public TInvestDiagnosticPayloadBuilder(int maxRawPayloadLength) {
		this(JsonMapper.builder().build(), maxRawPayloadLength);
	}

	public TInvestDiagnosticPayloadBuilder(ObjectMapper objectMapper, int maxRawPayloadLength) {
		this.objectMapper = objectMapper;
		this.maxRawPayloadLength = Math.max(256, maxRawPayloadLength);
	}

	public DiagnosticJson build(TInvestDiagnosticPayload payload) {
		String full = write(payload.toMap(payload.trades().size()));
		if (full.length() <= maxRawPayloadLength) {
			return new DiagnosticJson(full, false);
		}
		int included = Math.min(payload.trades().size(), 20);
		while (included >= 0) {
			Map<String, Object> truncated = payload.toMap(included);
			truncated.put("truncated", true);
			truncated.put("originalTradeCount", payload.trades().size());
			truncated.put("includedTradeCount", included);
			String json = write(truncated);
			if (json.length() <= maxRawPayloadLength) {
				return new DiagnosticJson(json, true);
			}
			included = included == 0 ? -1 : Math.max(0, included / 2);
		}
		Map<String, Object> minimal = payload.toMap(0);
		minimal.put("truncated", true);
		minimal.put("originalTradeCount", payload.trades().size());
		minimal.put("includedTradeCount", 0);
		minimal.put("description", null);
		String json = write(minimal);
		if (json.length() > maxRawPayloadLength) {
			// Last resort: keep only identifiers — still valid JSON, never mid-string cut.
			Map<String, Object> tiny = new LinkedHashMap<>();
			tiny.put("apiOperationId", payload.apiOperationId());
			tiny.put("type", payload.type());
			tiny.put("truncated", true);
			tiny.put("originalTradeCount", payload.trades().size());
			tiny.put("includedTradeCount", 0);
			json = write(tiny);
		}
		return new DiagnosticJson(json, true);
	}

	private String write(Map<String, Object> payload) {
		try {
			return objectMapper.writeValueAsString(payload);
		}
		catch (JacksonException ex) {
			throw new IllegalStateException("Failed to serialize diagnostic payload", ex);
		}
	}

	public record DiagnosticJson(String json, boolean truncated) {
	}

	/**
	 * Structured diagnostic fields only — no token, auth, or owner metadata.
	 */
	public record TInvestDiagnosticPayload(
			String apiOperationId,
			String parentOperationId,
			String type,
			Integer typeCode,
			String state,
			String description,
			String occurredAt,
			String instrumentUid,
			String positionUid,
			String figi,
			String ticker,
			String classCode,
			Map<String, Object> payment,
			Map<String, Object> price,
			Map<String, Object> commission,
			Map<String, Object> accruedInterest,
			Long quantity,
			Long quantityDone,
			List<TInvestTradeData> trades,
			int childOperationsCount
	) {
		Map<String, Object> toMap(int tradeLimit) {
			Map<String, Object> map = new LinkedHashMap<>();
			map.put("apiOperationId", apiOperationId);
			map.put("parentOperationId", parentOperationId);
			map.put("type", type);
			map.put("typeCode", typeCode);
			map.put("state", state);
			map.put("description", description);
			map.put("occurredAt", occurredAt);
			map.put("instrumentUid", instrumentUid);
			map.put("positionUid", positionUid);
			map.put("figi", figi);
			map.put("ticker", ticker);
			map.put("classCode", classCode);
			map.put("payment", payment);
			map.put("price", price);
			map.put("commission", commission);
			map.put("accruedInterest", accruedInterest);
			map.put("quantity", quantity);
			map.put("quantityDone", quantityDone);
			List<Map<String, Object>> tradeMaps = new ArrayList<>();
			int limit = Math.min(Math.max(tradeLimit, 0), trades == null ? 0 : trades.size());
			for (int i = 0; i < limit; i++) {
				tradeMaps.add(tradeMap(trades.get(i)));
			}
			map.put("trades", tradeMaps);
			map.put("childOperationsCount", childOperationsCount);
			return map;
		}

		private static Map<String, Object> tradeMap(TInvestTradeData trade) {
			Map<String, Object> map = new LinkedHashMap<>();
			map.put("tradeNumber", trade.tradeNumber());
			map.put("occurredAt", trade.tradedAt() == null ? null : trade.tradedAt().toString());
			map.put("quantity", trade.quantity() == null ? null : trade.quantity().toPlainString());
			if (trade.price() == null) {
				map.put("price", null);
			}
			else {
				Map<String, Object> price = new LinkedHashMap<>();
				price.put("value", trade.price().value() == null ? null : trade.price().value().toPlainString());
				price.put("currency", trade.price().currency());
				map.put("price", price);
			}
			return map;
		}

		public static Map<String, Object> moneyMap(TInvestMoneyAmount amount) {
			if (amount == null) {
				return null;
			}
			Map<String, Object> map = new LinkedHashMap<>();
			map.put("value", amount.value() == null ? null : amount.value().toPlainString());
			map.put("currency", amount.currency());
			return map;
		}

		public static Map<String, Object> protoMoneyMap(long units, int nano, String currency) {
			Map<String, Object> map = new LinkedHashMap<>();
			map.put("units", units);
			map.put("nano", nano);
			map.put("currency", currency);
			return map;
		}

		public static Map<String, Object> accruedMap(TInvestMoneyAmount accrued) {
			if (accrued == null || accrued.value() == null) {
				return null;
			}
			Map<String, Object> map = new LinkedHashMap<>();
			map.put("value", accrued.value().toPlainString());
			map.put("currency", accrued.currency());
			return map;
		}
	}
}
