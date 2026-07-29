package com.evinfraspace.CapitalTracker.portfolio;

import java.math.BigDecimal;
import java.time.Instant;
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
 * Replays the full account operation timeline starting from an optional opening state and rejects
 * any state where cash in any currency or a position quantity would become negative.
 *
 * <p>Opening state is never converted into synthetic DEPOSIT/BUY operations.
 *
 * <p>Cash is tracked per {@link CurrencyCode}. A surplus in RUB never covers a shortfall in CNY.
 *
 * <p><b>Deterministic timeline order</b> (same for preview, confirm, repository history, and
 * portfolio calculations):
 * <ol>
 *   <li>{@code occurredAt} ascending</li>
 *   <li>{@code sourceOrder} ascending; {@code null} (manual / legacy) sorts last</li>
 *   <li>{@code externalId} ascending; {@code null} sorts last</li>
 *   <li>{@code createdAt} ascending</li>
 *   <li>{@code id} ascending</li>
 * </ol>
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
	 */
	public void validateAfterInsert(
			UUID accountId,
			OpeningPortfolioState openingState,
			List<PortfolioOperation> existing,
			PortfolioOperation candidate
	) {
		requireOperationsAfterOpening(accountId, openingState, List.of(candidate));
		List<PortfolioOperation> timeline = new ArrayList<>(existing.size() + 1);
		timeline.addAll(existing);
		timeline.add(candidate);
		validateMergedTimeline(accountId, openingState, timeline, Set.of(candidate.getId()));
	}

	/**
	 * Validates a fully merged timeline (existing + one or more candidates) against opening state.
	 */
	public void validateMergedTimeline(
			UUID accountId,
			OpeningPortfolioState openingState,
			List<PortfolioOperation> mergedTimeline,
			Set<UUID> newOperationIds
	) {
		requireOperationsAfterOpening(accountId, openingState, mergedTimeline);
		List<PortfolioOperation> timeline = new ArrayList<>(mergedTimeline);
		timeline.sort(TIMELINE_ORDER);

		Map<CurrencyCode, BigDecimal> cashByCurrency = initialCash(openingState);
		Map<UUID, BigDecimal> quantities = initialQuantities(openingState);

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
			}
			else {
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
			}
			else {
				quantities.put(instrumentId, next);
			}
		}
	}

	/**
	 * Finds the first cash/position violation, or null if valid. Does not throw.
	 * Does not check {@code occurredAt} vs opening effectiveAt — callers must do that separately
	 * when attributing import row errors.
	 */
	public TimelineFailure findFirstFailure(
			OpeningPortfolioState openingState,
			List<PortfolioOperation> sortedOrUnsortedTimeline
	) {
		List<PortfolioOperation> timeline = new ArrayList<>(sortedOrUnsortedTimeline);
		timeline.sort(TIMELINE_ORDER);

		Map<CurrencyCode, BigDecimal> cashByCurrency = initialCash(openingState);
		Map<UUID, BigDecimal> quantities = initialQuantities(openingState);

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
			}
			else {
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
			}
			else {
				quantities.put(instrumentId, next);
			}
		}
		return null;
	}

	public void requireOperationsAfterOpening(
			UUID accountId,
			OpeningPortfolioState openingState,
			List<PortfolioOperation> operations
	) {
		if (openingState == null || openingState.isEmpty()) {
			return;
		}
		Instant effectiveAt = openingState.effectiveAt();
		for (PortfolioOperation operation : operations) {
			if (!operation.getOccurredAt().isAfter(effectiveAt)) {
				throw DomainExceptions.operationNotAfterOpeningSnapshot(
						accountId,
						operation.getOccurredAt(),
						effectiveAt
				);
			}
		}
	}

	private static Map<CurrencyCode, BigDecimal> initialCash(OpeningPortfolioState openingState) {
		OpeningPortfolioState state = openingState == null ? OpeningPortfolioState.empty() : openingState;
		Map<CurrencyCode, BigDecimal> cash = new EnumMap<>(CurrencyCode.class);
		cash.putAll(state.cashByCurrency());
		return cash;
	}

	private static Map<UUID, BigDecimal> initialQuantities(OpeningPortfolioState openingState) {
		OpeningPortfolioState state = openingState == null ? OpeningPortfolioState.empty() : openingState;
		Map<UUID, BigDecimal> quantities = new LinkedHashMap<>();
		for (OpeningPositionState position : state.positions().values()) {
			quantities.put(position.instrumentId(), position.quantity());
		}
		return quantities;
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
