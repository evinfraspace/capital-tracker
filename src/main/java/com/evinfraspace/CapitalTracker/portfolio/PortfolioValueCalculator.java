package com.evinfraspace.CapitalTracker.portfolio;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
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
import com.evinfraspace.CapitalTracker.portfolio.dto.CurrencyValueBucket;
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
			CurrencyCode reportingCurrency,
			LocalDate date,
			List<PortfolioOperation> operations,
			java.time.Instant asOfInclusive
	) {
		Map<UUID, BigDecimal> positions = positionCalculator.positions(operations, asOfInclusive);
		Map<UUID, Instrument> instruments = loadInstruments(positions.keySet());
		MarketPriceLookup prices = loadPrices(positions.keySet(), date);
		return calculate(accountId, reportingCurrency, date, operations, asOfInclusive, instruments, prices);
	}

	/**
	 * Values the portfolio using preloaded instruments and prices (no per-position SQL).
	 * Does not convert or sum across currencies.
	 */
	public PortfolioValueResponse calculate(
			UUID accountId,
			CurrencyCode reportingCurrency,
			LocalDate date,
			List<PortfolioOperation> operations,
			java.time.Instant asOfInclusive,
			Map<UUID, Instrument> instruments,
			MarketPriceLookup prices
	) {
		Map<CurrencyCode, BigDecimal> cashByCurrency = positionCalculator.cashBalances(operations, asOfInclusive);
		Map<UUID, BigDecimal> positions = positionCalculator.positions(operations, asOfInclusive);

		Map<CurrencyCode, BigDecimal> positionsMvByCurrency = new EnumMap<>(CurrencyCode.class);
		List<PositionValueDto> positionValues = new ArrayList<>();

		for (Map.Entry<UUID, BigDecimal> entry : positions.entrySet()) {
			UUID instrumentId = entry.getKey();
			BigDecimal quantity = entry.getValue();
			Instrument instrument = instruments.get(instrumentId);
			if (instrument == null) {
				throw DomainExceptions.notFound("Instrument not found: " + instrumentId);
			}
			MarketPrice marketPrice = prices.requireLatestOnOrBefore(instrumentId, date);
			if (marketPrice.getCurrency() != instrument.getCurrency()) {
				throw DomainExceptions.currencyMismatch(
						"Market price currency " + marketPrice.getCurrency()
								+ " does not match instrument currency " + instrument.getCurrency()
								+ " for instrument " + instrumentId
				);
			}
			BigDecimal marketValue = MoneyMath.multiplyMoney(quantity, marketPrice.getPrice());
			CurrencyCode positionCurrency = instrument.getCurrency();
			positionsMvByCurrency.merge(positionCurrency, marketValue, BigDecimal::add);
			positionValues.add(new PositionValueDto(
					instrumentId,
					instrument.getTicker(),
					quantity,
					marketPrice.getPrice(),
					marketPrice.getPriceDate(),
					marketValue,
					positionCurrency
			));
		}

		Set<CurrencyCode> allCurrencies = EnumSet.noneOf(CurrencyCode.class);
		allCurrencies.addAll(cashByCurrency.keySet());
		allCurrencies.addAll(positionsMvByCurrency.keySet());

		List<CurrencyValueBucket> buckets = allCurrencies.stream()
				.sorted(Comparator.comparing(Enum::name))
				.map(currency -> {
					BigDecimal cash = MoneyMath.money(cashByCurrency.getOrDefault(currency, BigDecimal.ZERO));
					BigDecimal posMv = MoneyMath.money(positionsMvByCurrency.getOrDefault(currency, BigDecimal.ZERO));
					return new CurrencyValueBucket(currency, cash, posMv, MoneyMath.money(cash.add(posMv)));
				})
				.filter(b -> b.cashBalance().signum() != 0 || b.positionsMarketValue().signum() != 0)
				.toList();

		List<CurrencyCode> unconverted = buckets.stream()
				.map(CurrencyValueBucket::currency)
				.filter(c -> c != reportingCurrency)
				.toList();

		PortfolioValuationStatus status = unconverted.isEmpty()
				? PortfolioValuationStatus.COMPLETE
				: PortfolioValuationStatus.FX_REQUIRED;

		BigDecimal reportingCash = MoneyMath.money(
				cashByCurrency.getOrDefault(reportingCurrency, BigDecimal.ZERO)
		);
		BigDecimal reportingPositionsMv = MoneyMath.money(
				positionsMvByCurrency.getOrDefault(reportingCurrency, BigDecimal.ZERO)
		);
		BigDecimal totalValue = status == PortfolioValuationStatus.COMPLETE
				? MoneyMath.money(reportingCash.add(reportingPositionsMv))
				: null;

		return new PortfolioValueResponse(
				accountId,
				date,
				reportingCurrency,
				reportingCash,
				reportingPositionsMv,
				totalValue,
				List.copyOf(positionValues),
				reportingCurrency,
				status,
				List.copyOf(buckets),
				List.copyOf(unconverted)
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
