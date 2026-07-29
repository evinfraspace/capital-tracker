package com.evinfraspace.CapitalTracker.portfolio;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import org.springframework.stereotype.Component;

import com.evinfraspace.CapitalTracker.common.CurrencyCode;
import com.evinfraspace.CapitalTracker.common.error.DomainExceptions;
import com.evinfraspace.CapitalTracker.operation.PortfolioOperation;

/**
 * Replays the full account operation timeline and rejects any state where cash in any currency
 * or a position quantity would become negative. Used before persisting a new (possibly backdated)
 * operation or a batch of imported operations.
 *
 * <p>Cash is tracked per {@link CurrencyCode}. A surplus in RUB never covers a shortfall in CNY.
 *
 * <p><b>Deterministic timeline order</b> (same for preview, confirm, repository history, and
 * portfolio calculations):
 * <ol>
 *   <li>{@code occurredAt} ascending</li>
 *   <li>{@code sourceOrder} ascending; {@code null} (manual / legacy) sorts last</li>
 *   <li>{@code externalId} ascending; {@code null} sorts last
 *       ({@code sourceOperationId} for imports — final stable tie-breaker when
 *       {@code sourceOrder} is shared)</li>
 *   <li>{@code createdAt} ascending</li>
 *   <li>{@code id} ascending</li>
 * </ol>
 *
 * <p>{@code sourceOrder} is not required to be unique; {@code externalId}/{@code sourceOperationId}
 * resolves ties. Preview must use the same fields that will be persisted — do not fabricate order
 * via synthetic {@code createdAt} offsets.
 */
@Component
public class PortfolioTimelineValidator {

	public static final Comparator<PortfolioOperation> TIMELINE_ORDER = Comparator
			.comparing(PortfolioOperation::getOccurredAt)
			.thenComparing(PortfolioOperation::getSourceOrder, Comparator.nullsLast(Integer::compareTo))
			.thenComparing(PortfolioOperation::getExternalId, Comparator.nullsLast(String::compareTo))
			.thenComparing(PortfolioOperation::getCreatedAt)
			.thenComparing(PortfolioOperation::getId);

	/**
	 * Validates that inserting {@code candidate} into {@code existing} keeps every currency cash ≥ 0
	 * and every instrument quantity ≥ 0 after each step of the merged, deterministically sorted timeline.
	 *
	 * @param candidateId id of the operation being inserted (used to distinguish immediate vs
	 *                    subsequent timeline violations)
	 */
	public void validateAfterInsert(UUID accountId, List<PortfolioOperation> existing, PortfolioOperation candidate) {
		List<PortfolioOperation> timeline = new ArrayList<>(existing.size() + 1);
		timeline.addAll(existing);
		timeline.add(candidate);
		validateMergedTimeline(accountId, timeline, Set.of(candidate.getId()));
	}

	/**
	 * Validates a fully merged timeline (existing + one or more candidates).
	 * {@code newOperationIds} identifies which operations are being inserted so that
	 * immediate vs subsequent violations can be attributed correctly.
	 */
	public void validateMergedTimeline(
			UUID accountId,
			List<PortfolioOperation> mergedTimeline,
			Set<UUID> newOperationIds
	) {
		List<PortfolioOperation> timeline = new ArrayList<>(mergedTimeline);
		timeline.sort(TIMELINE_ORDER);

		Map<CurrencyCode, BigDecimal> cashByCurrency = new EnumMap<>(CurrencyCode.class);
		Map<UUID, BigDecimal> quantities = new LinkedHashMap<>();

		for (PortfolioOperation operation : timeline) {
			CurrencyCode currency = operation.getCurrency();
			BigDecimal cashBefore = cashByCurrency.getOrDefault(currency, BigDecimal.ZERO);
			BigDecimal cashDelta = CashFlowRules.cashDelta(operation);
			BigDecimal cashAfter = cashBefore.add(cashDelta);
			if (cashAfter.signum() < 0) {
				BigDecimal required = cashDelta.negate();
				rejectCash(accountId, newOperationIds, operation, currency, required, cashBefore);
			}
			if (cashAfter.signum() == 0) {
				cashByCurrency.remove(currency);
			} else {
				cashByCurrency.put(currency, cashAfter);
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
						newOperationIds,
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
			Set<UUID> newOperationIds,
			PortfolioOperation failing,
			CurrencyCode currency,
			BigDecimal required,
			BigDecimal available
	) {
		if (!newOperationIds.contains(failing.getId())) {
			throw DomainExceptions.portfolioTimelineViolation(
					accountId,
					failing.getOccurredAt(),
					"insufficient cash in " + currency
							+ " for subsequent operation " + failing.getId()
							+ " (type " + failing.getType()
							+ "): required " + required
							+ ", available " + available
			);
		}
		throw DomainExceptions.insufficientCash(
				accountId,
				currency,
				required,
				available,
				failing.getOccurredAt()
		);
	}

	private static void rejectPosition(
			UUID accountId,
			Set<UUID> newOperationIds,
			PortfolioOperation failing,
			UUID instrumentId,
			BigDecimal required,
			BigDecimal available
	) {
		if (!newOperationIds.contains(failing.getId())) {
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

	/**
	 * Finds the operation in {@code sortedTimeline} that would first violate cash/position
	 * invariants, or empty if the timeline is valid. Does not throw.
	 */
	public TimelineFailure findFirstFailure(List<PortfolioOperation> sortedOrUnsortedTimeline) {
		List<PortfolioOperation> timeline = new ArrayList<>(sortedOrUnsortedTimeline);
		timeline.sort(TIMELINE_ORDER);

		Map<CurrencyCode, BigDecimal> cashByCurrency = new EnumMap<>(CurrencyCode.class);
		Map<UUID, BigDecimal> quantities = new LinkedHashMap<>();

		for (PortfolioOperation operation : timeline) {
			CurrencyCode currency = operation.getCurrency();
			BigDecimal cashBefore = cashByCurrency.getOrDefault(currency, BigDecimal.ZERO);
			BigDecimal cashDelta = CashFlowRules.cashDelta(operation);
			BigDecimal cashAfter = cashBefore.add(cashDelta);
			if (cashAfter.signum() < 0) {
				return new TimelineFailure(
						operation,
						TimelineFailureKind.CASH,
						cashDelta.negate(),
						cashBefore,
						null,
						currency
				);
			}
			if (cashAfter.signum() == 0) {
				cashByCurrency.remove(currency);
			} else {
				cashByCurrency.put(currency, cashAfter);
			}

			UUID instrumentId = operation.getInstrumentId();
			BigDecimal qtyDelta = CashFlowRules.positionQuantityDelta(operation);
			if (instrumentId == null || qtyDelta.signum() == 0) {
				continue;
			}

			BigDecimal available = quantities.getOrDefault(instrumentId, BigDecimal.ZERO);
			BigDecimal next = available.add(qtyDelta);
			if (next.signum() < 0) {
				return new TimelineFailure(
						operation,
						TimelineFailureKind.POSITION,
						qtyDelta.negate(),
						available,
						instrumentId,
						null
				);
			}
			if (next.signum() == 0) {
				quantities.remove(instrumentId);
			} else {
				quantities.put(instrumentId, next);
			}
		}
		return null;
	}

	public enum TimelineFailureKind {
		CASH,
		POSITION
	}

	public record TimelineFailure(
			PortfolioOperation failingOperation,
			TimelineFailureKind kind,
			BigDecimal required,
			BigDecimal available,
			UUID instrumentId,
			CurrencyCode currency
	) {
		public TimelineFailure {
			Objects.requireNonNull(failingOperation);
			Objects.requireNonNull(kind);
			Objects.requireNonNull(required);
			Objects.requireNonNull(available);
		}
	}
}
