package com.evinfraspace.CapitalTracker.portfolio;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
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
import com.evinfraspace.CapitalTracker.common.error.DomainException;
import com.evinfraspace.CapitalTracker.instrument.Instrument;
import com.evinfraspace.CapitalTracker.instrument.InstrumentType;
import com.evinfraspace.CapitalTracker.marketprice.MarketPrice;

class PositionPriceResolverTest {

	private static final ZoneId ZONE = ZoneId.of("Europe/Helsinki");
	private static final Instant EFFECTIVE_AT = Instant.parse("2026-01-01T00:00:00Z");
	private static final LocalDate OPENING_DATE = LocalDate.of(2026, 1, 1);

	private final UUID instrumentId = UUID.randomUUID();
	private final UUID otherInstrumentId = UUID.randomUUID();
	private final Instrument instrument = new Instrument(
			instrumentId, null, "SBER", "Sber", InstrumentType.STOCK, CurrencyCode.RUB
	);
	private final Instrument otherInstrument = new Instrument(
			otherInstrumentId, null, "GAZP", "Gazp", InstrumentType.STOCK, CurrencyCode.RUB
	);

	@Test
	void atEffectiveAt_usesOpeningValuationPrice_notMarketPriceSameDay() {
		OpeningPortfolioState opening = opening(Map.of(
				instrumentId, position("10", "1000")
		));
		MarketPriceLookup prices = MarketPriceLookup.from(List.of(
				price(instrumentId, "2026-01-01", "1010")
		));

		PositionPriceResolver.ResolvedPositionPrice resolved = PositionPriceResolver.resolve(
				instrumentId,
				instrument,
				opening,
				EFFECTIVE_AT,
				OPENING_DATE,
				ZONE,
				prices
		);

		assertTrue(resolved.fromOpeningSnapshot());
		assertEquals(0, new BigDecimal("1000").compareTo(resolved.unitPrice()));
	}

	@Test
	void afterOpening_ignoresMarketPriceBeforeTrackingStart() {
		OpeningPortfolioState opening = opening(Map.of(
				instrumentId, position("10", "1000")
		));
		MarketPriceLookup prices = MarketPriceLookup.from(List.of(
				price(instrumentId, "2025-12-31", "900")
		));

		DomainException ex = assertThrows(
				DomainException.class,
				() -> PositionPriceResolver.resolve(
						instrumentId,
						instrument,
						opening,
						Instant.parse("2026-01-02T23:59:59Z"),
						LocalDate.of(2026, 1, 2),
						ZONE,
						prices
				)
		);
		assertEquals("MISSING_MARKET_PRICE", ex.getCode());
	}

	@Test
	void afterOpening_marketPriceOnOpeningDateIsAllowed() {
		OpeningPortfolioState opening = opening(Map.of(
				instrumentId, position("10", "1000")
		));
		MarketPriceLookup prices = MarketPriceLookup.from(List.of(
				price(instrumentId, "2026-01-01", "1010")
		));

		PositionPriceResolver.ResolvedPositionPrice resolved = PositionPriceResolver.resolve(
				instrumentId,
				instrument,
				opening,
				Instant.parse("2026-01-02T23:59:59Z"),
				LocalDate.of(2026, 1, 2),
				ZONE,
				prices
		);

		assertFalse(resolved.fromOpeningSnapshot());
		assertEquals(0, new BigDecimal("1010").compareTo(resolved.unitPrice()));
		assertEquals(LocalDate.of(2026, 1, 1), resolved.priceDate());
	}

	@Test
	void afterOpening_newerMarketPriceHasPriority() {
		OpeningPortfolioState opening = opening(Map.of(
				instrumentId, position("10", "1000")
		));
		MarketPriceLookup prices = MarketPriceLookup.from(List.of(
				price(instrumentId, "2025-12-31", "900"),
				price(instrumentId, "2026-01-01", "1010"),
				price(instrumentId, "2026-01-02", "1020")
		));

		PositionPriceResolver.ResolvedPositionPrice resolved = PositionPriceResolver.resolve(
				instrumentId,
				instrument,
				opening,
				Instant.parse("2026-01-03T23:59:59Z"),
				LocalDate.of(2026, 1, 3),
				ZONE,
				prices
		);

		assertFalse(resolved.fromOpeningSnapshot());
		assertEquals(0, new BigDecimal("1020").compareTo(resolved.unitPrice()));
		assertEquals(LocalDate.of(2026, 1, 2), resolved.priceDate());
	}

	@Test
	void postOpeningBuy_doesNotUseOtherOpeningValuationPrice() {
		OpeningPortfolioState opening = opening(Map.of(
				instrumentId, position("10", "1000")
		));
		MarketPriceLookup prices = MarketPriceLookup.empty();

		DomainException ex = assertThrows(
				DomainException.class,
				() -> PositionPriceResolver.resolve(
						otherInstrumentId,
						otherInstrument,
						opening,
						Instant.parse("2026-01-05T23:59:59Z"),
						LocalDate.of(2026, 1, 5),
						ZONE,
						prices
				)
		);
		assertEquals("MISSING_MARKET_PRICE", ex.getCode());
	}

	@Test
	void postOpeningBuy_usesLatestOnOrBeforeWithoutOpeningLowerBound() {
		OpeningPortfolioState opening = opening(Map.of(
				instrumentId, position("10", "1000")
		));
		MarketPriceLookup prices = MarketPriceLookup.from(List.of(
				price(otherInstrumentId, "2025-12-31", "50")
		));

		PositionPriceResolver.ResolvedPositionPrice resolved = PositionPriceResolver.resolve(
				otherInstrumentId,
				otherInstrument,
				opening,
				Instant.parse("2026-01-05T23:59:59Z"),
				LocalDate.of(2026, 1, 5),
				ZONE,
				prices
		);

		assertFalse(resolved.fromOpeningSnapshot());
		assertEquals(0, new BigDecimal("50").compareTo(resolved.unitPrice()));
	}

	@Test
	void accountWithoutOpening_usesLatestOnOrBefore() {
		MarketPriceLookup prices = MarketPriceLookup.from(List.of(
				price(instrumentId, "2025-12-31", "900")
		));

		PositionPriceResolver.ResolvedPositionPrice resolved = PositionPriceResolver.resolve(
				instrumentId,
				instrument,
				OpeningPortfolioState.empty(),
				Instant.parse("2026-01-02T23:59:59Z"),
				LocalDate.of(2026, 1, 2),
				ZONE,
				prices
		);

		assertFalse(resolved.fromOpeningSnapshot());
		assertEquals(0, new BigDecimal("900").compareTo(resolved.unitPrice()));
	}

	private OpeningPortfolioState opening(Map<UUID, OpeningPositionState> positions) {
		return new OpeningPortfolioState(
				EFFECTIVE_AT,
				Map.of(CurrencyCode.RUB, new BigDecimal("1000")),
				positions
		);
	}

	private OpeningPositionState position(String quantity, String valuationUnitPrice) {
		return new OpeningPositionState(
				instrumentId,
				new BigDecimal(quantity),
				new BigDecimal(valuationUnitPrice),
				CurrencyCode.RUB
		);
	}

	private static MarketPrice price(UUID instrumentId, String date, String value) {
		return new MarketPrice(
				UUID.randomUUID(),
				instrumentId,
				LocalDate.parse(date),
				new BigDecimal(value),
				CurrencyCode.RUB,
				"MANUAL"
		);
	}
}
