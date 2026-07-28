package com.evinfraspace.CapitalTracker.marketprice;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.evinfraspace.CapitalTracker.common.MoneyMath;
import com.evinfraspace.CapitalTracker.common.error.DomainExceptions;
import com.evinfraspace.CapitalTracker.instrument.Instrument;
import com.evinfraspace.CapitalTracker.instrument.InstrumentService;
import com.evinfraspace.CapitalTracker.marketprice.dto.CreateMarketPriceRequest;
import com.evinfraspace.CapitalTracker.marketprice.dto.MarketPriceResponse;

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
		if (repository.existsByInstrumentIdAndPriceDateAndSource(
				instrument.getId(),
				request.priceDate(),
				source
		)) {
			throw DomainExceptions.conflict(
					"MARKET_PRICE_EXISTS",
					"Market price already exists for instrument=" + instrument.getId()
							+ " date=" + request.priceDate()
							+ " source=" + source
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
}
