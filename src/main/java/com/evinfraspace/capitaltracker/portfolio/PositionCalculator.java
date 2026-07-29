package com.evinfraspace.CapitalTracker.portfolio;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import org.springframework.stereotype.Component;

import com.evinfraspace.CapitalTracker.common.CurrencyCode;
import com.evinfraspace.CapitalTracker.common.error.DomainExceptions;
import com.evinfraspace.CapitalTracker.operation.PortfolioOperation;

@Component
public class PositionCalculator {

	/**
	 * Cash balances by currency as of {@code asOfInclusive}, starting from opening state.
	 * Currencies are never summed together. Zero balances are omitted from the map.
	 */
	public Map<CurrencyCode, BigDecimal> cashBalances(
			OpeningPortfolioState openingState,
			List<PortfolioOperation> operations,
			Instant asOfInclusive
	) {
		Objects.requireNonNull(openingState, "openingState");
		requireNotBeforeTrackingStart(openingState, asOfInclusive);

		Map<CurrencyCode, BigDecimal> cash = new EnumMap<>(CurrencyCode.class);
		if (openingState.isPresent()) {
			if (!asOfInclusive.isAfter(openingState.effectiveAt())) {
				seedCash(cash, openingState);
				return omitZeroCash(cash);
			}
			seedCash(cash, openingState);
		}

		for (PortfolioOperation operation : operations) {
			if (operation.getOccurredAt().isAfter(asOfInclusive)) {
				continue;
			}
			CurrencyCode currency = operation.getCurrency();
			BigDecimal next = cash.getOrDefault(currency, BigDecimal.ZERO)
					.add(CashFlowRules.cashDelta(operation));
			if (next.signum() == 0) {
				cash.remove(currency);
			}
			else {
				cash.put(currency, next);
			}
		}
		return cash;
	}

	/**
	 * Returns the balance of a single currency. Does not sum currencies and never picks a currency
	 * implicitly.
	 */
	public BigDecimal cashBalance(
			OpeningPortfolioState openingState,
			List<PortfolioOperation> operations,
			Instant asOfInclusive,
			CurrencyCode currency
	) {
		return cashBalances(openingState, operations, asOfInclusive)
				.getOrDefault(currency, BigDecimal.ZERO);
	}

	public Map<UUID, BigDecimal> positionQuantities(
			OpeningPortfolioState openingState,
			List<PortfolioOperation> operations,
			Instant asOfInclusive
	) {
		Objects.requireNonNull(openingState, "openingState");
		requireNotBeforeTrackingStart(openingState, asOfInclusive);

		Map<UUID, BigDecimal> quantities = new LinkedHashMap<>();
		if (openingState.isPresent()) {
			if (!asOfInclusive.isAfter(openingState.effectiveAt())) {
				seedQuantities(quantities, openingState);
				return quantities;
			}
			seedQuantities(quantities, openingState);
		}

		for (PortfolioOperation operation : operations) {
			if (operation.getOccurredAt().isAfter(asOfInclusive)) {
				continue;
			}
			UUID instrumentId = operation.getInstrumentId();
			if (instrumentId == null) {
				continue;
			}
			BigDecimal delta = CashFlowRules.positionQuantityDelta(operation);
			if (delta.signum() == 0) {
				continue;
			}
			BigDecimal available = quantities.getOrDefault(instrumentId, BigDecimal.ZERO);
			BigDecimal next = available.add(delta);
			if (next.signum() < 0) {
				throw DomainExceptions.insufficientPosition(
						operation.getAccountId(),
						instrumentId,
						delta.negate(),
						available,
						operation.getOccurredAt()
				);
			}
			if (next.signum() == 0) {
				quantities.remove(instrumentId);
			}
			else {
				quantities.put(instrumentId, next);
			}
		}
		return quantities;
	}

	/**
	 * @deprecated Use {@link #positionQuantities(OpeningPortfolioState, List, Instant)}.
	 */
	public Map<UUID, BigDecimal> positions(
			OpeningPortfolioState openingState,
			List<PortfolioOperation> operations,
			Instant asOfInclusive
	) {
		return positionQuantities(openingState, operations, asOfInclusive);
	}

	public BigDecimal quantityAt(
			OpeningPortfolioState openingState,
			List<PortfolioOperation> operations,
			UUID instrumentId,
			Instant asOfInclusive
	) {
		return positionQuantities(openingState, operations, asOfInclusive)
				.getOrDefault(instrumentId, BigDecimal.ZERO);
	}

	private static void requireNotBeforeTrackingStart(OpeningPortfolioState openingState, Instant asOfInclusive) {
		if (openingState.isPresent() && asOfInclusive.isBefore(openingState.effectiveAt())) {
			throw DomainExceptions.portfolioBeforeTrackingStart(
					null,
					asOfInclusive,
					openingState.effectiveAt()
			);
		}
	}

	private static void seedCash(Map<CurrencyCode, BigDecimal> cash, OpeningPortfolioState openingState) {
		cash.putAll(openingState.cashByCurrency());
	}

	private static void seedQuantities(Map<UUID, BigDecimal> quantities, OpeningPortfolioState openingState) {
		for (OpeningPositionState position : openingState.positions().values()) {
			quantities.put(position.instrumentId(), position.quantity());
		}
	}

	private static Map<CurrencyCode, BigDecimal> omitZeroCash(Map<CurrencyCode, BigDecimal> cash) {
		cash.entrySet().removeIf(e -> e.getValue().signum() == 0);
		return cash;
	}
}
