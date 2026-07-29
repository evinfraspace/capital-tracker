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
	private final PortfolioOperationRepository operationRepository;
	private final PortfolioValueCalculator valueCalculator;
	private final PortfolioChangeCalculator changeCalculator;
	private final EvaluationClock evaluationClock;

	public PortfolioService(
			BrokerAccountService accountService,
			PortfolioOperationRepository operationRepository,
			PortfolioValueCalculator valueCalculator,
			PortfolioChangeCalculator changeCalculator,
			EvaluationClock evaluationClock
	) {
		this.accountService = accountService;
		this.operationRepository = operationRepository;
		this.valueCalculator = valueCalculator;
		this.changeCalculator = changeCalculator;
		this.evaluationClock = evaluationClock;
	}

	@Transactional(readOnly = true)
	public PortfolioValueResponse value(UUID accountId, LocalDate date) {
		BrokerAccount account = accountService.requireAccount(accountId);
		Instant asOf = evaluationClock.endOfDay(date);
		List<PortfolioOperation> operations = operationRepository.findAllByAccountUpTo(accountId, asOf);
		return valueCalculator.calculate(accountId, account.getBaseCurrency(), date, operations, asOf);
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
		Instant toInclusive = evaluationClock.endOfDay(to);
		List<PortfolioOperation> allOperations = operationRepository.findAllByAccountUpTo(accountId, toInclusive);

		List<UUID> instrumentIds = PortfolioValueCalculator.instrumentIdsFrom(allOperations);
		Map<UUID, Instrument> instruments = valueCalculator.loadInstruments(instrumentIds);
		MarketPriceLookup prices = valueCalculator.loadPrices(instrumentIds, to);

		Instant fromInclusive = evaluationClock.endOfDay(from);
		PortfolioValueResponse start = valueCalculator.calculate(
				accountId,
				account.getBaseCurrency(),
				from,
				allOperations,
				fromInclusive,
				instruments,
				prices
		);
		PortfolioValueResponse end = valueCalculator.calculate(
				accountId,
				account.getBaseCurrency(),
				to,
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

	/**
	 * Builds a time series of portfolio value and period baseline using one operations load,
	 * one instrument batch, one market-price batch, then in-memory valuation per point.
	 */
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
	 *
	 * <p>Aggregate change/history require:
	 * <ul>
	 *   <li>every valuation in the period to be {@link PortfolioValuationStatus#COMPLETE};</li>
	 *   <li>every cash-affecting operation in the period to use the reporting currency
	 *       (zero foreign net balance is not enough — see {@link PortfolioFxPolicy}).</li>
	 * </ul>
	 * Otherwise throws {@code FX_CONVERSION_REQUIRED}. Callers that need multicurrency balances
	 * should use {@link #value} instead.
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
		List<LocalDate> dates = PortfolioHistoryDateGenerator.generate(from, to, interval);

		Instant seriesEnd = evaluationClock.endOfDay(to);
		List<PortfolioOperation> allOperations = operationRepository.findAllByAccountUpTo(accountId, seriesEnd);

		List<UUID> instrumentIds = PortfolioValueCalculator.instrumentIdsFrom(allOperations);
		Map<UUID, Instrument> instruments = valueCalculator.loadInstruments(instrumentIds);
		MarketPriceLookup prices = valueCalculator.loadPrices(instrumentIds, to);

		Instant startAsOf = evaluationClock.endOfDay(from);
		PortfolioValueResponse startValue = valueCalculator.calculate(
				accountId,
				account.getBaseCurrency(),
				from,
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
			Instant asOf = evaluationClock.endOfDay(date);
			PortfolioValueResponse pointValue = valueCalculator.calculate(
					accountId,
					account.getBaseCurrency(),
					date,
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

	/**
	 * End-of-period value plus optional FX warning for the dashboard when aggregates are unavailable.
	 */
	@Transactional(readOnly = true)
	public PortfolioValueResponse valueAt(UUID accountId, LocalDate date) {
		return value(accountId, date);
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
