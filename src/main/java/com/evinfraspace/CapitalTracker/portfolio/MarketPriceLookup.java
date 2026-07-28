package com.evinfraspace.CapitalTracker.portfolio;

import java.time.LocalDate;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.NavigableMap;
import java.util.TreeMap;
import java.util.UUID;

import com.evinfraspace.CapitalTracker.common.error.DomainExceptions;
import com.evinfraspace.CapitalTracker.marketprice.MarketPrice;

/**
 * In-memory lookup of the latest market price on or before a date, built from a batch load.
 */
public final class MarketPriceLookup {

	private final Map<UUID, NavigableMap<LocalDate, MarketPrice>> byInstrument;

	private MarketPriceLookup(Map<UUID, NavigableMap<LocalDate, MarketPrice>> byInstrument) {
		this.byInstrument = byInstrument;
	}

	public static MarketPriceLookup from(Collection<MarketPrice> prices) {
		Map<UUID, NavigableMap<LocalDate, MarketPrice>> map = new HashMap<>();
		for (MarketPrice price : prices) {
			map.computeIfAbsent(price.getInstrumentId(), id -> new TreeMap<>())
					.put(price.getPriceDate(), price);
		}
		return new MarketPriceLookup(map);
	}

	public static MarketPriceLookup empty() {
		return new MarketPriceLookup(Map.of());
	}

	public MarketPrice requireLatestOnOrBefore(UUID instrumentId, LocalDate asOfDate) {
		NavigableMap<LocalDate, MarketPrice> series = byInstrument.get(instrumentId);
		if (series == null || series.isEmpty()) {
			throw DomainExceptions.missingMarketPrice(
					"No market price for instrument " + instrumentId + " on or before " + asOfDate
			);
		}
		Map.Entry<LocalDate, MarketPrice> floor = series.floorEntry(asOfDate);
		if (floor == null) {
			throw DomainExceptions.missingMarketPrice(
					"No market price for instrument " + instrumentId + " on or before " + asOfDate
			);
		}
		return floor.getValue();
	}

	public List<MarketPrice> allPrices() {
		return byInstrument.values().stream()
				.flatMap(m -> m.values().stream())
				.toList();
	}
}
