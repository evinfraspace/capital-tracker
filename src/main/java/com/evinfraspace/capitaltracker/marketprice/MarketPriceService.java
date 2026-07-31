package com.evinfraspace.CapitalTracker.marketprice;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.evinfraspace.CapitalTracker.common.MoneyMath;
import com.evinfraspace.CapitalTracker.common.error.DomainExceptions;
import com.evinfraspace.CapitalTracker.instrument.Instrument;
import com.evinfraspace.CapitalTracker.instrument.InstrumentService;
import com.evinfraspace.CapitalTracker.marketprice.dto.CreateMarketPriceRequest;
import com.evinfraspace.CapitalTracker.marketprice.dto.MarketPriceResponse;
import com.evinfraspace.CapitalTracker.marketprice.dto.MarketPriceUpsertItem;

@Service
public class MarketPriceService {

	private final MarketPriceRepository repository;
	private final InstrumentService instrumentService;

	public MarketPriceService(MarketPriceRepository repository, InstrumentService instrumentService) {
		this.repository = repository;
		this.instrumentService = instrumentService;
	}

	@Transactional
	public MarketPriceResponse create(CreateMarketPriceRequest request) {
		Instrument instrument = instrumentService.requireInstrument(request.instrumentId());
		if (request.currency() != instrument.getCurrency()) {
			throw DomainExceptions.currencyMismatch(
					"Market price currency " + request.currency()
							+ " does not match instrument currency " + instrument.getCurrency()
			);
		}

		String source = request.source().trim();
		if (repository.existsByInstrumentIdAndPriceDate(instrument.getId(), request.priceDate())) {
			throw DomainExceptions.conflict(
					"MARKET_PRICE_EXISTS",
					"Market price already exists for instrument=" + instrument.getId()
							+ " date=" + request.priceDate()
			);
		}

		MarketPrice price = new MarketPrice(
				UUID.randomUUID(),
				instrument.getId(),
				request.priceDate(),
				MoneyMath.price(request.price()),
				request.currency(),
				source
		);
		return MarketPriceResponse.from(repository.save(price));
	}

	/**
	 * Inserts prices that do not yet exist for {@code (instrumentId, priceDate)}.
	 * Existing rows are left unchanged (manual and previously synced prices are preserved).
	 */
	@Transactional
	public UpsertResult insertMissing(List<MarketPriceUpsertItem> items) {
		if (items == null || items.isEmpty()) {
			return new UpsertResult(0, 0);
		}

		Set<UUID> instrumentIds = new HashSet<>();
		LocalDate minDate = null;
		LocalDate maxDate = null;
		for (MarketPriceUpsertItem item : items) {
			instrumentIds.add(item.instrumentId());
			if (minDate == null || item.priceDate().isBefore(minDate)) {
				minDate = item.priceDate();
			}
			if (maxDate == null || item.priceDate().isAfter(maxDate)) {
				maxDate = item.priceDate();
			}
		}

		Set<String> existingKeys = new HashSet<>();
		for (MarketPrice existing : repository.findAllByInstrumentIdInAndPriceDateBetween(
				instrumentIds, minDate, maxDate
		)) {
			existingKeys.add(key(existing.getInstrumentId(), existing.getPriceDate()));
		}

		List<MarketPrice> toInsert = new ArrayList<>();
		int skipped = 0;
		Set<String> batchKeys = new HashSet<>();
		for (MarketPriceUpsertItem item : items) {
			String k = key(item.instrumentId(), item.priceDate());
			if (existingKeys.contains(k) || !batchKeys.add(k)) {
				skipped++;
				continue;
			}
			toInsert.add(new MarketPrice(
					UUID.randomUUID(),
					item.instrumentId(),
					item.priceDate(),
					MoneyMath.price(item.price()),
					item.currency(),
					item.source().trim()
			));
		}
		if (!toInsert.isEmpty()) {
			repository.saveAll(toInsert);
		}
		return new UpsertResult(toInsert.size(), skipped);
	}

	@Transactional(readOnly = true)
	public List<MarketPriceResponse> search(UUID instrumentId, LocalDate from, LocalDate to) {
		return repository.search(instrumentId, from, to).stream()
				.map(MarketPriceResponse::from)
				.toList();
	}

	@Transactional(readOnly = true)
	public MarketPrice requireLatestOnOrBefore(UUID instrumentId, LocalDate asOfDate) {
		return repository.findLatestOnOrBefore(instrumentId, asOfDate)
				.orElseThrow(() -> DomainExceptions.missingMarketPrice(
						"No market price for instrument " + instrumentId + " on or before " + asOfDate
				));
	}

	private static String key(UUID instrumentId, LocalDate priceDate) {
		return instrumentId + "|" + priceDate;
	}

	public record UpsertResult(int inserted, int skipped) {
	}
}
