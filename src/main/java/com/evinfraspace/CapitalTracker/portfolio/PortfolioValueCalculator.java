package com.evinfraspace.CapitalTracker.portfolio;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.stereotype.Component;

import com.evinfraspace.CapitalTracker.common.CurrencyCode;
import com.evinfraspace.CapitalTracker.common.MoneyMath;
import com.evinfraspace.CapitalTracker.common.error.DomainExceptions;
import com.evinfraspace.CapitalTracker.instrument.Instrument;
import com.evinfraspace.CapitalTracker.instrument.InstrumentRepository;
import com.evinfraspace.CapitalTracker.marketprice.MarketPrice;
import com.evinfraspace.CapitalTracker.marketprice.MarketPriceRepository;
import com.evinfraspace.CapitalTracker.operation.PortfolioOperation;
import com.evinfraspace.CapitalTracker.portfolio.dto.PositionValueDto;
import com.evinfraspace.CapitalTracker.portfolio.dto.PortfolioValueResponse;

@Component
public class PortfolioValueCalculator {

	private final PositionCalculator positionCalculator;
	private final MarketPriceRepository marketPriceRepository;
	private final InstrumentRepository instrumentRepository;

	public PortfolioValueCalculator(
			PositionCalculator positionCalculator,
			MarketPriceRepository marketPriceRepository,
			InstrumentRepository instrumentRepository
	) {
		this.positionCalculator = positionCalculator;
		this.marketPriceRepository = marketPriceRepository;
		this.instrumentRepository = instrumentRepository;
	}

	public PortfolioValueResponse calculate(
			UUID accountId,
			CurrencyCode baseCurrency,
			LocalDate date,
			List<PortfolioOperation> operations,
			java.time.Instant asOfInclusive
	) {
		Map<UUID, BigDecimal> positions = positionCalculator.positions(operations, asOfInclusive);
		Map<UUID, Instrument> instruments = loadInstruments(positions.keySet());
		MarketPriceLookup prices = loadPrices(positions.keySet(), date);
		return calculate(accountId, baseCurrency, date, operations, asOfInclusive, instruments, prices);
	}

	/**
	 * Values the portfolio using preloaded instruments and prices (no per-position SQL).
	 */
	public PortfolioValueResponse calculate(
			UUID accountId,
			CurrencyCode baseCurrency,
			LocalDate date,
			List<PortfolioOperation> operations,
			java.time.Instant asOfInclusive,
			Map<UUID, Instrument> instruments,
			MarketPriceLookup prices
	) {
		BigDecimal cash = MoneyMath.money(positionCalculator.cashBalance(operations, asOfInclusive));
		Map<UUID, BigDecimal> positions = positionCalculator.positions(operations, asOfInclusive);

		List<PositionValueDto> positionValues = new ArrayList<>();
		BigDecimal positionsMarketValue = MoneyMath.zeroMoney();

		for (Map.Entry<UUID, BigDecimal> entry : positions.entrySet()) {
			UUID instrumentId = entry.getKey();
			BigDecimal quantity = entry.getValue();
			Instrument instrument = instruments.get(instrumentId);
			if (instrument == null) {
				throw DomainExceptions.notFound("Instrument not found: " + instrumentId);
			}
			MarketPrice marketPrice = prices.requireLatestOnOrBefore(instrumentId, date);
			if (marketPrice.getCurrency() != baseCurrency) {
				throw DomainExceptions.currencyMismatch(
						"Market price currency " + marketPrice.getCurrency()
								+ " is incompatible with account currency " + baseCurrency
								+ " for instrument " + instrumentId
				);
			}
			BigDecimal marketValue = MoneyMath.multiplyMoney(quantity, marketPrice.getPrice());
			positionsMarketValue = positionsMarketValue.add(marketValue);
			positionValues.add(new PositionValueDto(
					instrumentId,
					instrument.getTicker(),
					quantity,
					marketPrice.getPrice(),
					marketPrice.getPriceDate(),
					marketValue
			));
		}

		BigDecimal totalValue = MoneyMath.money(cash.add(positionsMarketValue));
		return new PortfolioValueResponse(
				accountId,
				date,
				baseCurrency,
				cash,
				MoneyMath.money(positionsMarketValue),
				totalValue,
				List.copyOf(positionValues)
		);
	}

	public Map<UUID, Instrument> loadInstruments(Collection<UUID> instrumentIds) {
		if (instrumentIds == null || instrumentIds.isEmpty()) {
			return Map.of();
		}
		return instrumentRepository.findAllById(instrumentIds).stream()
				.collect(Collectors.toMap(Instrument::getId, Function.identity()));
	}

	public MarketPriceLookup loadPrices(Collection<UUID> instrumentIds, LocalDate toDateInclusive) {
		if (instrumentIds == null || instrumentIds.isEmpty()) {
			return MarketPriceLookup.empty();
		}
		List<MarketPrice> prices = marketPriceRepository.findAllByInstrumentIdInAndPriceDateLessThanEqual(
				instrumentIds,
				toDateInclusive
		);
		return MarketPriceLookup.from(prices);
	}

	/**
	 * Collects instrument ids referenced by operations (for batch preload).
	 */
	public static List<UUID> instrumentIdsFrom(List<PortfolioOperation> operations) {
		return operations.stream()
				.map(PortfolioOperation::getInstrumentId)
				.filter(id -> id != null)
				.distinct()
				.toList();
	}
}
