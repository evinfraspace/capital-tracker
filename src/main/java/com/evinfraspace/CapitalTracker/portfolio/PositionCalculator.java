package com.evinfraspace.CapitalTracker.portfolio;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.stereotype.Component;

import com.evinfraspace.CapitalTracker.common.CurrencyCode;
import com.evinfraspace.CapitalTracker.common.error.DomainExceptions;
import com.evinfraspace.CapitalTracker.operation.PortfolioOperation;

@Component
public class PositionCalculator {

	/**
	 * Cash balances by currency as of {@code asOfInclusive}. Currencies are never summed together.
	 * Zero balances are omitted from the map.
	 */
	public Map<CurrencyCode, BigDecimal> cashBalances(List<PortfolioOperation> operations, Instant asOfInclusive) {
		Map<CurrencyCode, BigDecimal> cash = new EnumMap<>(CurrencyCode.class);
		for (PortfolioOperation operation : operations) {
			if (operation.getOccurredAt().isAfter(asOfInclusive)) {
				continue;
			}
			CurrencyCode currency = operation.getCurrency();
			BigDecimal next = cash.getOrDefault(currency, BigDecimal.ZERO)
					.add(CashFlowRules.cashDelta(operation));
			if (next.signum() == 0) {
				cash.remove(currency);
			} else {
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
			List<PortfolioOperation> operations,
			Instant asOfInclusive,
			CurrencyCode currency
	) {
		return cashBalances(operations, asOfInclusive).getOrDefault(currency, BigDecimal.ZERO);
	}

	public Map<UUID, BigDecimal> positions(List<PortfolioOperation> operations, Instant asOfInclusive) {
		Map<UUID, BigDecimal> quantities = new LinkedHashMap<>();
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
			} else {
				quantities.put(instrumentId, next);
			}
		}
		return quantities;
	}

	public BigDecimal quantityAt(List<PortfolioOperation> operations, UUID instrumentId, Instant asOfInclusive) {
		return positions(operations, asOfInclusive).getOrDefault(instrumentId, BigDecimal.ZERO);
	}
}
