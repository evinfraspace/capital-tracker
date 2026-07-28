package com.evinfraspace.CapitalTracker.portfolio;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.stereotype.Component;

import com.evinfraspace.CapitalTracker.common.error.DomainExceptions;
import com.evinfraspace.CapitalTracker.operation.PortfolioOperation;

@Component
public class PositionCalculator {

	public BigDecimal cashBalance(List<PortfolioOperation> operations, Instant asOfInclusive) {
		BigDecimal cash = BigDecimal.ZERO;
		for (PortfolioOperation operation : operations) {
			if (operation.getOccurredAt().isAfter(asOfInclusive)) {
				continue;
			}
			cash = cash.add(CashFlowRules.cashDelta(operation));
		}
		return cash;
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
