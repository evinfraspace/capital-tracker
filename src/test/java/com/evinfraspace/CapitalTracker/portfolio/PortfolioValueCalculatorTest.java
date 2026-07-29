package com.evinfraspace.CapitalTracker.portfolio;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.evinfraspace.CapitalTracker.common.CurrencyCode;
import com.evinfraspace.CapitalTracker.instrument.Instrument;
import com.evinfraspace.CapitalTracker.instrument.InstrumentType;
import com.evinfraspace.CapitalTracker.marketprice.MarketPrice;
import com.evinfraspace.CapitalTracker.operation.OperationSource;
import com.evinfraspace.CapitalTracker.operation.OperationType;
import com.evinfraspace.CapitalTracker.operation.PortfolioOperation;
import com.evinfraspace.CapitalTracker.portfolio.dto.CurrencyValueBucket;
import com.evinfraspace.CapitalTracker.portfolio.dto.PortfolioValueResponse;

class PortfolioValueCalculatorTest {

	private final PortfolioValueCalculator calculator = new PortfolioValueCalculator(
			new PositionCalculator(),
			null,
			null,
			new EvaluationClock(ZoneId.of("Europe/Helsinki"))
	);
	private final UUID accountId = UUID.randomUUID();
	private final UUID rubInstrumentId = UUID.randomUUID();
	private final UUID cnyInstrumentId = UUID.randomUUID();

	@Test
	void singleCurrencyValuationIsCompleteWithTotalValue() {
		List<PortfolioOperation> ops = List.of(
				cash(OperationType.DEPOSIT, "100000", CurrencyCode.RUB, "2024-01-01T10:00:00Z"),
				trade(OperationType.BUY, rubInstrumentId, "10", "1000", "10000", CurrencyCode.RUB, "2024-01-02T10:00:00Z")
		);
		Instrument fund = instrument(rubInstrumentId, "TEST", InstrumentType.FUND, CurrencyCode.RUB);
		MarketPrice price = price(rubInstrumentId, "2024-01-15", "1100", CurrencyCode.RUB);

		PortfolioValueResponse value = calculator.calculate(
				accountId,
				CurrencyCode.RUB,
				LocalDate.parse("2024-01-15"),
				OpeningPortfolioState.empty(),
				ops,
				Instant.parse("2024-01-15T23:59:59Z"),
				Map.of(rubInstrumentId, fund),
				MarketPriceLookup.from(List.of(price))
		);

		assertEquals(PortfolioValuationStatus.COMPLETE, value.valuationStatus());
		assertEquals(0, new BigDecimal("101000.00").compareTo(value.totalValue()));
		assertEquals(List.of(), value.unconvertedCurrencies());
		assertEquals(1, value.currencyBuckets().size());
		assertEquals(CurrencyCode.RUB, value.currencyBuckets().getFirst().currency());
	}

	@Test
	void multicurrencyCashYieldsFxRequiredNullTotalAndSortedUnconverted() {
		List<PortfolioOperation> ops = List.of(
				cash(OperationType.DEPOSIT, "100000", CurrencyCode.RUB, "2024-01-01T10:00:00Z"),
				cash(OperationType.DEPOSIT, "500", CurrencyCode.CNY, "2024-01-01T11:00:00Z"),
				cash(OperationType.DEPOSIT, "50", CurrencyCode.USD, "2024-01-02T10:00:00Z")
		);

		PortfolioValueResponse value = calculator.calculate(
				accountId,
				CurrencyCode.RUB,
				LocalDate.parse("2024-01-15"),
				OpeningPortfolioState.empty(),
				ops,
				Instant.parse("2024-01-15T23:59:59Z"),
				Map.of(),
				MarketPriceLookup.empty()
		);

		assertEquals(PortfolioValuationStatus.FX_REQUIRED, value.valuationStatus());
		assertNull(value.totalValue());
		assertEquals(0, new BigDecimal("100000.00").compareTo(value.cashBalance()));
		assertEquals(List.of(CurrencyCode.CNY, CurrencyCode.USD), value.unconvertedCurrencies());
		assertEquals(
				List.of(CurrencyCode.CNY, CurrencyCode.RUB, CurrencyCode.USD),
				value.currencyBuckets().stream().map(CurrencyValueBucket::currency).toList()
		);
		assertTrue(value.currencyBuckets().stream().noneMatch(b ->
				b.currency() != CurrencyCode.RUB && b.subtotal().signum() == 0
		));
	}

	@Test
	void foreignPositionBucketMarksFxRequired() {
		List<PortfolioOperation> ops = List.of(
				cash(OperationType.DEPOSIT, "10000", CurrencyCode.CNY, "2024-01-01T10:00:00Z"),
				trade(OperationType.BUY, cnyInstrumentId, "10", "100", "1000", CurrencyCode.CNY, "2024-01-02T10:00:00Z")
		);
		Instrument stock = instrument(cnyInstrumentId, "CNY1", InstrumentType.STOCK, CurrencyCode.CNY);
		MarketPrice price = price(cnyInstrumentId, "2024-01-15", "110", CurrencyCode.CNY);

		PortfolioValueResponse value = calculator.calculate(
				accountId,
				CurrencyCode.RUB,
				LocalDate.parse("2024-01-15"),
				OpeningPortfolioState.empty(),
				ops,
				Instant.parse("2024-01-15T23:59:59Z"),
				Map.of(cnyInstrumentId, stock),
				MarketPriceLookup.from(List.of(price))
		);

		assertEquals(PortfolioValuationStatus.FX_REQUIRED, value.valuationStatus());
		assertNull(value.totalValue());
		assertEquals(List.of(CurrencyCode.CNY), value.unconvertedCurrencies());
		assertEquals(1, value.currencyBuckets().size());
		CurrencyValueBucket bucket = value.currencyBuckets().getFirst();
		assertEquals(CurrencyCode.CNY, bucket.currency());
		assertEquals(0, new BigDecimal("9000.00").compareTo(bucket.cashBalance()));
		assertEquals(0, new BigDecimal("1100.00").compareTo(bucket.positionsMarketValue()));
	}

	private PortfolioOperation cash(OperationType type, String amount, CurrencyCode currency, String at) {
		return new PortfolioOperation(
				UUID.randomUUID(),
				accountId,
				null,
				Instant.parse(at),
				type,
				null,
				null,
				new BigDecimal(amount),
				BigDecimal.ZERO,
				new BigDecimal(amount),
				BigDecimal.ZERO,
				currency,
				null,
				null,
				OperationSource.MANUAL,
				Instant.parse(at),
				null,
				null
		);
	}

	private PortfolioOperation trade(
			OperationType type,
			UUID instrumentId,
			String quantity,
			String unitPrice,
			String amount,
			CurrencyCode currency,
			String at
	) {
		return new PortfolioOperation(
				UUID.randomUUID(),
				accountId,
				instrumentId,
				Instant.parse(at),
				type,
				new BigDecimal(quantity),
				new BigDecimal(unitPrice),
				new BigDecimal(amount),
				BigDecimal.ZERO,
				new BigDecimal(amount),
				BigDecimal.ZERO,
				currency,
				null,
				null,
				OperationSource.MANUAL,
				Instant.parse(at),
				null,
				null
		);
	}

	private static Instrument instrument(UUID id, String ticker, InstrumentType type, CurrencyCode currency) {
		return new Instrument(id, null, ticker, ticker, type, currency);
	}

	private static MarketPrice price(UUID instrumentId, String date, String price, CurrencyCode currency) {
		return new MarketPrice(
				UUID.randomUUID(),
				instrumentId,
				LocalDate.parse(date),
				new BigDecimal(price),
				currency,
				"MANUAL"
		);
	}
}
