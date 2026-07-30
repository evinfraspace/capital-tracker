package com.evinfraspace.CapitalTracker.tinvest.application.mapping;

import java.util.Map;
import java.util.UUID;

import com.evinfraspace.CapitalTracker.common.CurrencyCode;

/**
 * Immutable lookup data required by the T-Invest anti-corruption mapper.
 * All database access is completed before this context is constructed.
 */
public record TInvestMappingContext(
		String externalAccountId,
		UUID internalAccountId,
		Map<String, UUID> linkedInstruments,
		Map<String, CurrencyCode> instrumentCurrencies,
		int sourceOrderBase,
		int maxRawPayloadLength
) {

	public TInvestMappingContext {
		linkedInstruments = linkedInstruments == null ? Map.of() : Map.copyOf(linkedInstruments);
		instrumentCurrencies = instrumentCurrencies == null ? Map.of() : Map.copyOf(instrumentCurrencies);
		if (sourceOrderBase < 0) {
			throw new IllegalArgumentException("sourceOrderBase must be non-negative");
		}
		if (maxRawPayloadLength < 0) {
			throw new IllegalArgumentException("maxRawPayloadLength must be non-negative");
		}
	}

	public UUID instrumentId(String instrumentUid) {
		return instrumentUid == null ? null : linkedInstruments.get(instrumentUid);
	}

	public CurrencyCode instrumentCurrency(String instrumentUid) {
		return instrumentUid == null ? null : instrumentCurrencies.get(instrumentUid);
	}
}
