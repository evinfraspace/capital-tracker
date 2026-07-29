package com.evinfraspace.CapitalTracker.portfolio;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.evinfraspace.CapitalTracker.account.AccountOpeningSnapshotService;
import com.evinfraspace.CapitalTracker.account.BrokerAccount;
import com.evinfraspace.CapitalTracker.account.BrokerAccountService;
import com.evinfraspace.CapitalTracker.common.MoneyMath;
import com.evinfraspace.CapitalTracker.common.error.DomainExceptions;
import com.evinfraspace.CapitalTracker.instrument.Instrument;
import com.evinfraspace.CapitalTracker.operation.PortfolioOperation;
import com.evinfraspace.CapitalTracker.operation.PortfolioOperationRepository;
import com.evinfraspace.CapitalTracker.portfolio.dto.PortfolioChangeResponse;
import com.evinfraspace.CapitalTracker.portfolio.dto.PortfolioHistoryPoint;
import com.evinfraspace.CapitalTracker.portfolio.dto.PortfolioHistoryResponse;
import com.evinfraspace.CapitalTracker.portfolio.dto.PortfolioPeriodEvaluation;
import com.evinfraspace.CapitalTracker.portfolio.dto.PortfolioValueResponse;

@Service
public class PortfolioService {

	private final BrokerAccountService accountService;
	private final AccountOpeningSnapshotService openingSnapshotService;
	private final PortfolioOperationRepository operationRepository;
	private final PortfolioValueCalculator valueCalculator;
	private final PortfolioChangeCalculator changeCalculator;
	private final EvaluationClock evaluationClock;

	public PortfolioService(
			BrokerAccountService accountService,
			AccountOpeningSnapshotService openingSnapshotService,
			PortfolioOperationRepository operationRepository,
			PortfolioValueCalculator valueCalculator,
			PortfolioChangeCalculator changeCalculator,
			EvaluationClock evaluationClock
	) {
		this.accountService = accountService;
		this.openingSnapshotService = openingSnapshotService;
		this.operationRepository = operationRepository;
		this.valueCalculator = valueCalculator;
		this.changeCalculator = changeCalculator;
		this.evaluationClock = evaluationClock;
	}

	@Transactional(readOnly = true)
	public PortfolioValueResponse value(UUID accountId, LocalDate date) {
		BrokerAccount account = accountService.requireAccount(accountId);
		OpeningPortfolioState opening = openingSnapshotService.loadOpeningState(accountId);
		Instant asOf = resolveValuationInstant(accountId, opening, date);
		List<PortfolioOperation> operations = operationRepository.findAllByAccountUpTo(accountId, asOf);
		return valueCalculator.calculate(
				accountId,
				account.getBaseCurrency(),
				date,
				opening,
				operations,
				asOf
		);
	}

	@Transactional(readOnly = true)
	public PortfolioChangeResponse change(UUID accountId, LocalDate from, LocalDate to) {
		if (to.isBefore(from)) {
			throw DomainExceptions.badRequest(
					"INVALID_PERIOD",
					"Parameter 'to' must be on or after 'from'"
			);
		}
		BrokerAccount account = accountService.requireAccount(accountId);
		OpeningPortfolioState opening = openingSnapshotService.loadOpeningState(accountId);
		requirePeriodNotBeforeTrackingStart(accountId, opening, from);

		Instant toInclusive = evaluationClock.endOfDay(to);
		List<PortfolioOperation> allOperations = operationRepository.findAllByAccountUpTo(accountId, toInclusive);

		List<UUID> instrumentIds = PortfolioValueCalculator.instrumentIdsFrom(opening, allOperations);
		Map<UUID, Instrument> instruments = valueCalculator.loadInstruments(instrumentIds);
		MarketPriceLookup prices = valueCalculator.loadPrices(instrumentIds, to);

		Instant fromInclusive = resolveValuationInstant(accountId, opening, from);
		PortfolioValueResponse start = valueCalculator.calculate(
				accountId,
				account.getBaseCurrency(),
				from,
				opening,
				allOperations,
				fromInclusive,
				instruments,
				prices
		);
		PortfolioValueResponse end = valueCalculator.calculate(
				accountId,
				account.getBaseCurrency(),
				to,
				opening,
				allOperations,
				toInclusive,
				instruments,
				prices
		);
		PortfolioFxPolicy.requireAggregateValuationAvailable(start, end);
		List<PortfolioOperation> periodOperations = filterPeriod(allOperations, fromInclusive, toInclusive);
		PortfolioFxPolicy.requireReportingCurrencyOperations(account.getBaseCurrency(), periodOperations);
		return changeCalculator.calculate(start, end, periodOperations);
	}

	@Transactional(readOnly = true)
	public PortfolioHistoryResponse history(
			UUID accountId,
			LocalDate from,
			LocalDate to,
			HistoryInterval interval
	) {
		return evaluatePeriod(accountId, from, to, interval).history();
	}

	/**
	 * Single coherent period evaluation for the dashboard: history points, period change metrics,
	 * and end-date positions without separate value/change/history recalculations.
	 */
	@Transactional(readOnly = true)
	public PortfolioPeriodEvaluation evaluatePeriod(
			UUID accountId,
			LocalDate from,
			LocalDate to,
			HistoryInterval interval
	) {
		if (interval == null) {
			throw DomainExceptions.badRequest("INVALID_INTERVAL", "Parameter 'interval' is required");
		}
		if (to.isBefore(from)) {
			throw DomainExceptions.badRequest(
					"INVALID_PERIOD",
					"Parameter 'to' must be on or after 'from'"
			);
		}

		BrokerAccount account = accountService.requireAccount(accountId);
		OpeningPortfolioState opening = openingSnapshotService.loadOpeningState(accountId);
		requirePeriodNotBeforeTrackingStart(accountId, opening, from);

		List<LocalDate> dates = PortfolioHistoryDateGenerator.generate(from, to, interval);

		Instant seriesEnd = evaluationClock.endOfDay(to);
		List<PortfolioOperation> allOperations = operationRepository.findAllByAccountUpTo(accountId, seriesEnd);

		List<UUID> instrumentIds = PortfolioValueCalculator.instrumentIdsFrom(opening, allOperations);
		Map<UUID, Instrument> instruments = valueCalculator.loadInstruments(instrumentIds);
		MarketPriceLookup prices = valueCalculator.loadPrices(instrumentIds, to);

		Instant startAsOf = resolveValuationInstant(accountId, opening, from);
		PortfolioValueResponse startValue = valueCalculator.calculate(
				accountId,
				account.getBaseCurrency(),
				from,
				opening,
				allOperations,
				startAsOf,
				instruments,
				prices
		);

		Instant fromExclusive = startAsOf;
		Instant toInclusive = evaluationClock.endOfDay(to);
		List<PortfolioOperation> fullPeriodOperations = filterPeriod(allOperations, fromExclusive, toInclusive);
		PortfolioFxPolicy.requireAggregateValuationAvailable(startValue);
		PortfolioFxPolicy.requireReportingCurrencyOperations(account.getBaseCurrency(), fullPeriodOperations);

		List<PortfolioHistoryPoint> points = new ArrayList<>(dates.size());
		PortfolioValueResponse endValue = startValue;

		for (LocalDate date : dates) {
			Instant asOf = resolveValuationInstant(accountId, opening, date);
			PortfolioValueResponse pointValue = valueCalculator.calculate(
					accountId,
					account.getBaseCurrency(),
					date,
					opening,
					allOperations,
					asOf,
					instruments,
					prices
			);
			PortfolioFxPolicy.requireAggregateValuationAvailable(startValue, pointValue);
			List<PortfolioOperation> periodOperations = filterPeriod(allOperations, fromExclusive, asOf);
			PortfolioChangeResponse pointChange = changeCalculator.calculate(startValue, pointValue, periodOperations);

			BigDecimal netExternal = pointChange.netExternalCashFlow();
			BigDecimal periodBaseline = MoneyMath.money(startValue.totalValue().add(netExternal));
			BigDecimal investmentResult = pointChange.investmentResult();

			points.add(PortfolioHistoryPoint.of(
					date,
					pointValue.totalValue(),
					periodBaseline,
					netExternal,
					investmentResult
			));
			endValue = pointValue;
		}

		PortfolioFxPolicy.requireAggregateValuationAvailable(startValue, endValue);
		PortfolioChangeResponse change = changeCalculator.calculate(startValue, endValue, fullPeriodOperations);

		PortfolioHistoryResponse history = new PortfolioHistoryResponse(
				accountId,
				from,
				to,
				interval,
				account.getBaseCurrency(),
				List.copyOf(points)
		);

		return new PortfolioPeriodEvaluation(change, endValue, history);
	}

	@Transactional(readOnly = true)
	public PortfolioValueResponse valueAt(UUID accountId, LocalDate date) {
		return value(accountId, date);
	}

	/**
	 * Valuation instant for a calendar date. On the tracking-start local date, uses
	 * {@code effectiveAt} so the first history/change point reflects the opening snapshot.
	 */
	Instant resolveValuationInstant(UUID accountId, OpeningPortfolioState opening, LocalDate date) {
		if (opening.isPresent()) {
			LocalDate trackingStartDate = opening.effectiveAt().atZone(evaluationClock.zoneId()).toLocalDate();
			if (date.isBefore(trackingStartDate)) {
				throw DomainExceptions.portfolioBeforeTrackingStart(
						accountId,
						evaluationClock.endOfDay(date),
						opening.effectiveAt()
				);
			}
			if (date.equals(trackingStartDate)) {
				return opening.effectiveAt();
			}
		}
		return evaluationClock.endOfDay(date);
	}

	private void requirePeriodNotBeforeTrackingStart(
			UUID accountId,
			OpeningPortfolioState opening,
			LocalDate from
	) {
		if (opening.isEmpty()) {
			return;
		}
		LocalDate trackingStartDate = opening.effectiveAt().atZone(evaluationClock.zoneId()).toLocalDate();
		if (from.isBefore(trackingStartDate)) {
			throw DomainExceptions.portfolioBeforeTrackingStart(
					accountId,
					evaluationClock.endOfDay(from),
					opening.effectiveAt()
			);
		}
	}

	private static List<PortfolioOperation> filterPeriod(
			List<PortfolioOperation> operations,
			Instant fromExclusive,
			Instant toInclusive
	) {
		return operations.stream()
				.filter(op -> op.getOccurredAt().isAfter(fromExclusive)
						&& !op.getOccurredAt().isAfter(toInclusive))
				.toList();
	}
}
