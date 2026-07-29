package com.evinfraspace.CapitalTracker.portfolio;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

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
	private final EvaluationClock evaluationClock;

	public PortfolioValueCalculator(
			PositionCalculator positionCalculator,
			MarketPriceRepository marketPriceRepository,
			InstrumentRepository instrumentRepository,
			EvaluationClock evaluationClock
	) {
		this.positionCalculator = positionCalculator;
		this.marketPriceRepository = marketPriceRepository;
		this.instrumentRepository = instrumentRepository;
		this.evaluationClock = evaluationClock;
	}

	public PortfolioValueResponse calculate(
			UUID accountId,
			CurrencyCode reportingCurrency,
			LocalDate date,
			OpeningPortfolioState openingState,
			List<PortfolioOperation> operations,
			java.time.Instant asOfInclusive
	) {
		OpeningPortfolioState opening = openingState == null ? OpeningPortfolioState.empty() : openingState;
		Map<UUID, BigDecimal> positions = positionCalculator.positionQuantities(opening, operations, asOfInclusive);
		Set<UUID> instrumentIds = new HashSet<>(positions.keySet());
		instrumentIds.addAll(opening.positions().keySet());
		Map<UUID, Instrument> instruments = loadInstruments(instrumentIds);
		MarketPriceLookup prices = loadPrices(instrumentIds, date);
		return calculate(accountId, reportingCurrency, date, opening, operations, asOfInclusive, instruments, prices);
	}

	/**
	 * Values the portfolio using preloaded instruments and prices (no per-position SQL).
	 * Does not convert or sum across currencies.
	 */
	public PortfolioValueResponse calculate(
			UUID accountId,
			CurrencyCode reportingCurrency,
			LocalDate date,
			OpeningPortfolioState openingState,
			List<PortfolioOperation> operations,
			java.time.Instant asOfInclusive,
			Map<UUID, Instrument> instruments,
			MarketPriceLookup prices
	) {
		OpeningPortfolioState opening = openingState == null ? OpeningPortfolioState.empty() : openingState;
		Map<CurrencyCode, BigDecimal> cashByCurrency = positionCalculator.cashBalances(
				opening,
				operations,
				asOfInclusive
		);
		Map<UUID, BigDecimal> positions = positionCalculator.positionQuantities(opening, operations, asOfInclusive);
		ZoneId zoneId = evaluationClock.zoneId();

		Map<CurrencyCode, BigDecimal> positionsMvByCurrency = new EnumMap<>(CurrencyCode.class);
		List<PositionValueDto> positionValues = new ArrayList<>();

		for (Map.Entry<UUID, BigDecimal> entry : positions.entrySet()) {
			UUID instrumentId = entry.getKey();
			BigDecimal quantity = entry.getValue();
			Instrument instrument = instruments.get(instrumentId);
			if (instrument == null) {
				throw DomainExceptions.notFound("Instrument not found: " + instrumentId);
			}
			PositionPriceResolver.ResolvedPositionPrice resolved = PositionPriceResolver.resolve(
					instrumentId,
					instrument,
					opening,
					asOfInclusive,
					date,
					zoneId,
					prices
			);
			BigDecimal marketValue = MoneyMath.multiplyMoney(quantity, resolved.unitPrice());
			CurrencyCode positionCurrency = resolved.currency();
			positionsMvByCurrency.merge(positionCurrency, marketValue, BigDecimal::add);
			positionValues.add(new PositionValueDto(
					instrumentId,
					instrument.getTicker(),
					quantity,
					resolved.unitPrice(),
					resolved.priceDate(),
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
	 * Collects instrument ids referenced by operations and opening positions (for batch preload).
	 */
	public static List<UUID> instrumentIdsFrom(
			OpeningPortfolioState openingState,
			List<PortfolioOperation> operations
	) {
		OpeningPortfolioState opening = openingState == null ? OpeningPortfolioState.empty() : openingState;
		Stream<UUID> fromOps = operations.stream()
				.map(PortfolioOperation::getInstrumentId)
				.filter(id -> id != null);
		Stream<UUID> fromOpening = opening.positions().keySet().stream();
		return Stream.concat(fromOps, fromOpening).distinct().toList();
	}

	/**
	 * @deprecated Prefer {@link #instrumentIdsFrom(OpeningPortfolioState, List)}.
	 */
	public static List<UUID> instrumentIdsFrom(List<PortfolioOperation> operations) {
		return instrumentIdsFrom(OpeningPortfolioState.empty(), operations);
	}
}
