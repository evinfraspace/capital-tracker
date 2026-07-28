package com.evinfraspace.CapitalTracker.portfolio;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.stereotype.Component;

import com.evinfraspace.CapitalTracker.common.error.DomainExceptions;
import com.evinfraspace.CapitalTracker.operation.PortfolioOperation;

/**
 * Replays the full account operation timeline and rejects any state where cash or a position
 * quantity would become negative. Used before persisting a new (possibly backdated) operation.
 */
@Component
public class PortfolioTimelineValidator {

	private static final Comparator<PortfolioOperation> TIMELINE_ORDER = Comparator
			.comparing(PortfolioOperation::getOccurredAt)
			.thenComparing(PortfolioOperation::getCreatedAt)
			.thenComparing(PortfolioOperation::getId);

	/**
	 * Validates that inserting {@code candidate} into {@code existing} keeps cash ≥ 0 and every
	 * instrument quantity ≥ 0 after each step of the merged, deterministically sorted timeline.
	 *
	 * @param candidateId id of the operation being inserted (used to distinguish immediate vs
	 *                    subsequent timeline violations)
	 */
	public void validateAfterInsert(UUID accountId, List<PortfolioOperation> existing, PortfolioOperation candidate) {
		List<PortfolioOperation> timeline = new ArrayList<>(existing.size() + 1);
		timeline.addAll(existing);
		timeline.add(candidate);
		timeline.sort(TIMELINE_ORDER);

		BigDecimal cash = BigDecimal.ZERO;
		Map<UUID, BigDecimal> quantities = new LinkedHashMap<>();

		for (PortfolioOperation operation : timeline) {
			BigDecimal cashBefore = cash;
			BigDecimal cashDelta = CashFlowRules.cashDelta(operation);
			cash = cash.add(cashDelta);
			if (cash.signum() < 0) {
				BigDecimal required = cashDelta.negate();
				rejectCash(accountId, candidate.getId(), operation, required, cashBefore);
			}

			UUID instrumentId = operation.getInstrumentId();
			BigDecimal qtyDelta = CashFlowRules.positionQuantityDelta(operation);
			if (instrumentId == null || qtyDelta.signum() == 0) {
				continue;
			}

			BigDecimal available = quantities.getOrDefault(instrumentId, BigDecimal.ZERO);
			BigDecimal next = available.add(qtyDelta);
			if (next.signum() < 0) {
				rejectPosition(
						accountId,
						candidate.getId(),
						operation,
						instrumentId,
						qtyDelta.negate(),
						available
				);
			}
			if (next.signum() == 0) {
				quantities.remove(instrumentId);
			} else {
				quantities.put(instrumentId, next);
			}
		}
	}

	private static void rejectCash(
			UUID accountId,
			UUID candidateId,
			PortfolioOperation failing,
			BigDecimal required,
			BigDecimal available
	) {
		if (!failing.getId().equals(candidateId)) {
			throw DomainExceptions.portfolioTimelineViolation(
					accountId,
					failing.getOccurredAt(),
					"insufficient cash for subsequent operation " + failing.getId()
							+ " (type " + failing.getType()
							+ "): required " + required
							+ ", available " + available
			);
		}
		throw DomainExceptions.insufficientCash(accountId, required, available, failing.getOccurredAt());
	}

	private static void rejectPosition(
			UUID accountId,
			UUID candidateId,
			PortfolioOperation failing,
			UUID instrumentId,
			BigDecimal required,
			BigDecimal available
	) {
		if (!failing.getId().equals(candidateId)) {
			throw DomainExceptions.portfolioTimelineViolation(
					accountId,
					failing.getOccurredAt(),
					"insufficient position of instrument " + instrumentId
							+ " for subsequent operation " + failing.getId()
							+ " (type " + failing.getType()
							+ "): required " + required
							+ ", available " + available
			);
		}
		throw DomainExceptions.insufficientPosition(
				accountId,
				instrumentId,
				required,
				available,
				failing.getOccurredAt()
		);
	}
}
