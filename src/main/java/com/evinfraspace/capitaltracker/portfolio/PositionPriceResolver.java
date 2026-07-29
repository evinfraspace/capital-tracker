package com.evinfraspace.CapitalTracker.portfolio;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Optional;
import java.util.UUID;

import com.evinfraspace.CapitalTracker.common.CurrencyCode;
import com.evinfraspace.CapitalTracker.common.error.DomainExceptions;
import com.evinfraspace.CapitalTracker.instrument.Instrument;
import com.evinfraspace.CapitalTracker.marketprice.MarketPrice;

/**
 * Centralized position unit-price resolution for valuation.
 *
 * <ul>
 *   <li>At opening {@code effectiveAt}: use snapshot {@code valuationUnitPrice}.</li>
 *   <li>After {@code effectiveAt} for positions present in the opening snapshot:
 *       market price only in {@code [openingEffectiveDate, valuationDate]};
 *       prices before tracking start are ignored; missing later price → {@code MISSING_MARKET_PRICE}.</li>
 *   <li>After {@code effectiveAt} for positions not in the opening snapshot:
 *       latest market price on or before the valuation date (no opening lower bound).</li>
 * </ul>
 */
public final class PositionPriceResolver {

	private PositionPriceResolver() {
	}

	public static ResolvedPositionPrice resolve(
			UUID instrumentId,
			Instrument instrument,
			OpeningPortfolioState openingState,
			Instant asOfInclusive,
			LocalDate valuationDate,
			ZoneId zoneId,
			MarketPriceLookup prices
	) {
		PositionPriceContext context = PositionPriceContext.from(
				instrumentId,
				openingState,
				asOfInclusive,
				valuationDate,
				zoneId
		);
		return resolve(instrument, context, prices);
	}

	public static ResolvedPositionPrice resolve(
			Instrument instrument,
			PositionPriceContext context,
			MarketPriceLookup prices
	) {
		UUID instrumentId = context.instrumentId();
		if (context.useOpeningValuationPrice()) {
			if (!context.wasPresentInOpeningSnapshot()) {
				throw DomainExceptions.missingMarketPrice(
						"No opening valuation price for instrument " + instrumentId
								+ " at tracking start " + context.openingEffectiveAt()
				);
			}
			if (context.openingValuationCurrency() != instrument.getCurrency()) {
				throw DomainExceptions.currencyMismatch(
						"Opening valuation currency " + context.openingValuationCurrency()
								+ " does not match instrument currency " + instrument.getCurrency()
								+ " for instrument " + instrumentId
				);
			}
			return new ResolvedPositionPrice(
					context.openingValuationUnitPrice(),
					context.valuationDate(),
					instrument.getCurrency(),
					true
			);
		}

		Optional<MarketPrice> marketPrice;
		if (context.wasPresentInOpeningSnapshot()) {
			marketPrice = prices.findLatestInRange(
					instrumentId,
					context.openingEffectiveDate(),
					context.valuationDate()
			);
			if (marketPrice.isEmpty()) {
				throw DomainExceptions.missingMarketPrice(
						"No market price for instrument " + instrumentId
								+ " on or after tracking start " + context.openingEffectiveDate()
								+ " and on or before " + context.valuationDate()
				);
			}
		}
		else {
			marketPrice = prices.findLatestOnOrBefore(instrumentId, context.valuationDate());
			if (marketPrice.isEmpty()) {
				throw DomainExceptions.missingMarketPrice(
						"No market price for instrument " + instrumentId
								+ " on or before " + context.valuationDate()
				);
			}
		}

		MarketPrice price = marketPrice.get();
		if (price.getCurrency() != instrument.getCurrency()) {
			throw DomainExceptions.currencyMismatch(
					"Market price currency " + price.getCurrency()
							+ " does not match instrument currency " + instrument.getCurrency()
							+ " for instrument " + instrumentId
			);
		}
		return new ResolvedPositionPrice(
				price.getPrice(),
				price.getPriceDate(),
				price.getCurrency(),
				false
		);
	}

	/**
	 * Resolution context for one held position.
	 */
	public record PositionPriceContext(
			UUID instrumentId,
			Instant asOfInclusive,
			LocalDate valuationDate,
			Instant openingEffectiveAt,
			LocalDate openingEffectiveDate,
			BigDecimal openingValuationUnitPrice,
			CurrencyCode openingValuationCurrency,
			boolean wasPresentInOpeningSnapshot
	) {
		public boolean useOpeningValuationPrice() {
			return openingEffectiveAt != null && !asOfInclusive.isAfter(openingEffectiveAt);
		}

		public static PositionPriceContext from(
				UUID instrumentId,
				OpeningPortfolioState openingState,
				Instant asOfInclusive,
				LocalDate valuationDate,
				ZoneId zoneId
		) {
			OpeningPortfolioState opening = openingState == null
					? OpeningPortfolioState.empty()
					: openingState;
			if (!opening.isPresent()) {
				return new PositionPriceContext(
						instrumentId,
						asOfInclusive,
						valuationDate,
						null,
						null,
						null,
						null,
						false
				);
			}
			OpeningPositionState openingPosition = opening.positions().get(instrumentId);
			boolean present = openingPosition != null;
			LocalDate openingDate = opening.effectiveAt().atZone(zoneId).toLocalDate();
			return new PositionPriceContext(
					instrumentId,
					asOfInclusive,
					valuationDate,
					opening.effectiveAt(),
					openingDate,
					present ? openingPosition.valuationUnitPrice() : null,
					present ? openingPosition.currency() : null,
					present
			);
		}
	}

	public record ResolvedPositionPrice(
			BigDecimal unitPrice,
			LocalDate priceDate,
			CurrencyCode currency,
			boolean fromOpeningSnapshot
	) {
	}
}
