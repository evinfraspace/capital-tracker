package com.evinfraspace.CapitalTracker.tinvest.application;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.stereotype.Service;

import com.evinfraspace.CapitalTracker.common.error.DomainException;
import com.evinfraspace.CapitalTracker.common.error.DomainExceptions;
import com.evinfraspace.CapitalTracker.config.CapitalTrackerProperties;
import com.evinfraspace.CapitalTracker.instrument.Instrument;
import com.evinfraspace.CapitalTracker.instrument.InstrumentService;
import com.evinfraspace.CapitalTracker.marketprice.MarketPriceService;
import com.evinfraspace.CapitalTracker.marketprice.dto.MarketPriceUpsertItem;
import com.evinfraspace.CapitalTracker.tinvest.TInvestErrorCodes;
import com.evinfraspace.CapitalTracker.tinvest.domain.TInvestCandleData;
import com.evinfraspace.CapitalTracker.tinvest.domain.TInvestGateway;
import com.evinfraspace.CapitalTracker.tinvest.dto.SyncMarketPricesRequest;
import com.evinfraspace.CapitalTracker.tinvest.dto.SyncMarketPricesResponse;

/**
 * Loads daily close prices from T-Invest into {@code market_price}.
 * API calls run outside DB transactions; persistence is short and batched.
 */
@Service
public class TInvestMarketPriceSyncService {

	public static final String SOURCE = "T_INVEST";

	private final TInvestGateway gateway;
	private final TInvestInstrumentLinkService instrumentLinkService;
	private final InstrumentService instrumentService;
	private final MarketPriceService marketPriceService;
	private final CapitalTrackerProperties properties;
	private final ZoneId appTimeZone;

	public TInvestMarketPriceSyncService(
			TInvestGateway gateway,
			TInvestInstrumentLinkService instrumentLinkService,
			InstrumentService instrumentService,
			MarketPriceService marketPriceService,
			CapitalTrackerProperties properties,
			ZoneId appTimeZone
	) {
		this.gateway = gateway;
		this.instrumentLinkService = instrumentLinkService;
		this.instrumentService = instrumentService;
		this.marketPriceService = marketPriceService;
		this.properties = properties;
		this.appTimeZone = appTimeZone;
	}

	public SyncMarketPricesResponse sync(SyncMarketPricesRequest request) {
		if (request.fromDate() == null || request.toDate() == null) {
			throw DomainExceptions.badRequest("INVALID_PERIOD", "fromDate and toDate are required");
		}
		if (request.toDate().isBefore(request.fromDate())) {
			throw DomainExceptions.badRequest("INVALID_PERIOD", "toDate must be on or after fromDate");
		}

		Map<String, UUID> links = resolveLinks(request.instrumentIds());
		CapitalTrackerProperties.TInvestProperties cfg = properties.getTInvest();
		if (links.size() > cfg.getMarketPriceMaxInstruments()) {
			throw DomainExceptions.badRequest(
					TInvestErrorCodes.T_INVEST_DISCOVERY_LIMIT_EXCEEDED,
					"Too many instruments for sync: " + links.size()
							+ " (max " + cfg.getMarketPriceMaxInstruments() + ")"
			);
		}

		Instant fromInclusive = request.fromDate().atStartOfDay(appTimeZone).toInstant();
		Instant toExclusive = request.toDate().plusDays(1).atStartOfDay(appTimeZone).toInstant();
		int chunkDays = Math.max(1, cfg.getMarketPriceMaxChunkDays());

		int inserted = 0;
		int skipped = 0;
		int synced = 0;
		List<SyncMarketPricesResponse.InstrumentFailure> failures = new ArrayList<>();

		for (Map.Entry<String, UUID> entry : links.entrySet()) {
			String uid = entry.getKey();
			UUID instrumentId = entry.getValue();
			try {
				Instrument instrument = instrumentService.requireInstrument(instrumentId);
				List<MarketPriceUpsertItem> candidates = fetchCandidates(
						uid, instrumentId, instrument, fromInclusive, toExclusive, chunkDays
				);
				MarketPriceService.UpsertResult result = marketPriceService.insertMissing(candidates);
				inserted += result.inserted();
				skipped += result.skipped();
				synced++;
			}
			catch (DomainException ex) {
				failures.add(new SyncMarketPricesResponse.InstrumentFailure(
						instrumentId, uid, ex.getCode(), ex.getMessage()
				));
			}
			catch (RuntimeException ex) {
				failures.add(new SyncMarketPricesResponse.InstrumentFailure(
						instrumentId,
						uid,
						TInvestErrorCodes.T_INVEST_API_UNAVAILABLE,
						ex.getMessage() == null ? ex.getClass().getSimpleName() : ex.getMessage()
				));
			}
		}

		return new SyncMarketPricesResponse(
				new SyncMarketPricesResponse.LocalDateRange(request.fromDate(), request.toDate()),
				links.size(),
				synced,
				failures.size(),
				inserted,
				skipped,
				List.copyOf(failures)
		);
	}

	private Map<String, UUID> resolveLinks(List<UUID> instrumentIds) {
		Map<String, UUID> all = instrumentLinkService.findAllLinkedInstrumentUids();
		if (instrumentIds == null || instrumentIds.isEmpty()) {
			if (all.isEmpty()) {
				throw DomainExceptions.badRequest(
						"T_INVEST_NO_LINKED_INSTRUMENTS",
						"No T-Invest instrument links found; link instruments first"
				);
			}
			return all;
		}
		Map<UUID, String> reverse = new LinkedHashMap<>();
		all.forEach((uid, id) -> reverse.put(id, uid));
		Map<String, UUID> selected = new LinkedHashMap<>();
		for (UUID instrumentId : instrumentIds) {
			if (instrumentId == null) {
				continue;
			}
			String uid = reverse.get(instrumentId);
			if (uid == null) {
				throw DomainExceptions.badRequest(
						"T_INVEST_INSTRUMENT_NOT_LINKED",
						"Instrument is not linked to a T-Invest UID: " + instrumentId
				);
			}
			selected.put(uid, instrumentId);
		}
		if (selected.isEmpty()) {
			throw DomainExceptions.badRequest(
					"T_INVEST_NO_LINKED_INSTRUMENTS",
					"No linked instruments selected for sync"
			);
		}
		return selected;
	}

	private List<MarketPriceUpsertItem> fetchCandidates(
			String instrumentUid,
			UUID instrumentId,
			Instrument instrument,
			Instant fromInclusive,
			Instant toExclusive,
			int chunkDays
	) {
		List<MarketPriceUpsertItem> items = new ArrayList<>();
		Instant chunkStart = fromInclusive;
		while (chunkStart.isBefore(toExclusive)) {
			Instant chunkEnd = chunkStart.plusSeconds(chunkDays * 24L * 60L * 60L);
			if (chunkEnd.isAfter(toExclusive)) {
				chunkEnd = toExclusive;
			}
			List<TInvestCandleData> candles = gateway.getDailyCandles(instrumentUid, chunkStart, chunkEnd);
			for (TInvestCandleData candle : candles) {
				if (candle == null || !candle.complete() || candle.time() == null || candle.close() == null) {
					continue;
				}
				if (candle.close().compareTo(BigDecimal.ZERO) <= 0) {
					continue;
				}
				LocalDate priceDate = candle.time().atZone(appTimeZone).toLocalDate();
				if (priceDate.isBefore(fromInclusive.atZone(appTimeZone).toLocalDate())
						|| priceDate.isAfter(toExclusive.atZone(appTimeZone).toLocalDate().minusDays(1))) {
					continue;
				}
				items.add(new MarketPriceUpsertItem(
						instrumentId,
						priceDate,
						candle.close(),
						instrument.getCurrency(),
						SOURCE
				));
			}
			chunkStart = chunkEnd;
		}
		return items;
	}
}
