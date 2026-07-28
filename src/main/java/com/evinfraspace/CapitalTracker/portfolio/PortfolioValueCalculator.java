package com.evinfraspace.CapitalTracker.portfolio;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.stereotype.Component;

import com.evinfraspace.CapitalTracker.common.CurrencyCode;
import com.evinfraspace.CapitalTracker.common.MoneyMath;
import com.evinfraspace.CapitalTracker.common.error.DomainExceptions;
import com.evinfraspace.CapitalTracker.instrument.Instrument;
import com.evinfraspace.CapitalTracker.instrument.InstrumentRepository;
import com.evinfraspace.CapitalTracker.marketprice.MarketPrice;
import com.evinfraspace.CapitalTracker.marketprice.MarketPriceService;
import com.evinfraspace.CapitalTracker.operation.PortfolioOperation;
import com.evinfraspace.CapitalTracker.portfolio.dto.PositionValueDto;
import com.evinfraspace.CapitalTracker.portfolio.dto.PortfolioValueResponse;

@Component
public class PortfolioValueCalculator {

	private final PositionCalculator positionCalculator;
	private final MarketPriceService marketPriceService;
	private final InstrumentRepository instrumentRepository;

	public PortfolioValueCalculator(
			PositionCalculator positionCalculator,
			MarketPriceService marketPriceService,
			InstrumentRepository instrumentRepository
	) {
		this.positionCalculator = positionCalculator;
		this.marketPriceService = marketPriceService;
		this.instrumentRepository = instrumentRepository;
	}

	public PortfolioValueResponse calculate(
			UUID accountId,
			CurrencyCode baseCurrency,
			LocalDate date,
			List<PortfolioOperation> operations,
			java.time.Instant asOfInclusive
	) {
		BigDecimal cash = MoneyMath.money(positionCalculator.cashBalance(operations, asOfInclusive));
		Map<UUID, BigDecimal> positions = positionCalculator.positions(operations, asOfInclusive);

		List<PositionValueDto> positionValues = new ArrayList<>();
		BigDecimal positionsMarketValue = MoneyMath.zeroMoney();

		for (Map.Entry<UUID, BigDecimal> entry : positions.entrySet()) {
			UUID instrumentId = entry.getKey();
			BigDecimal quantity = entry.getValue();
			Instrument instrument = instrumentRepository.findById(instrumentId)
					.orElseThrow(() -> DomainExceptions.notFound("Instrument not found: " + instrumentId));
			MarketPrice marketPrice = marketPriceService.requireLatestOnOrBefore(instrumentId, date);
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
}
