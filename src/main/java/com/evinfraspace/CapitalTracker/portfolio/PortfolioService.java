package com.evinfraspace.CapitalTracker.portfolio;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.evinfraspace.CapitalTracker.account.BrokerAccount;
import com.evinfraspace.CapitalTracker.account.BrokerAccountService;
import com.evinfraspace.CapitalTracker.common.error.DomainExceptions;
import com.evinfraspace.CapitalTracker.operation.PortfolioOperation;
import com.evinfraspace.CapitalTracker.operation.PortfolioOperationRepository;
import com.evinfraspace.CapitalTracker.portfolio.dto.PortfolioChangeResponse;
import com.evinfraspace.CapitalTracker.portfolio.dto.PortfolioHistoryPoint;
import com.evinfraspace.CapitalTracker.portfolio.dto.PortfolioHistoryResponse;
import com.evinfraspace.CapitalTracker.portfolio.dto.PortfolioValueResponse;

@Service
public class PortfolioService {

	private final BrokerAccountService accountService;
	private final PortfolioOperationRepository operationRepository;
	private final PortfolioValueCalculator valueCalculator;
	private final PortfolioChangeCalculator changeCalculator;

	public PortfolioService(
			BrokerAccountService accountService,
			PortfolioOperationRepository operationRepository,
			PortfolioValueCalculator valueCalculator,
			PortfolioChangeCalculator changeCalculator
	) {
		this.accountService = accountService;
		this.operationRepository = operationRepository;
		this.valueCalculator = valueCalculator;
		this.changeCalculator = changeCalculator;
	}

	@Transactional(readOnly = true)
	public PortfolioValueResponse value(UUID accountId, LocalDate date) {
		BrokerAccount account = accountService.requireAccount(accountId);
		Instant asOf = EvaluationClock.endOfDayUtc(date);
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
		PortfolioValueResponse start = value(accountId, from);
		PortfolioValueResponse end = value(accountId, to);
		Instant fromExclusive = EvaluationClock.endOfDayUtc(from);
		Instant toInclusive = EvaluationClock.endOfDayUtc(to);
		List<PortfolioOperation> periodOperations = operationRepository.findAllByAccountInPeriod(
				accountId,
				fromExclusive,
				toInclusive
		);
		return changeCalculator.calculate(start, end, periodOperations);
	}

	/**
	 * Builds a time series of portfolio value and cumulative change metrics using the same
	 * valuation and change calculators as the single-point endpoints.
	 */
	@Transactional(readOnly = true)
	public PortfolioHistoryResponse history(
			UUID accountId,
			LocalDate from,
			LocalDate to,
			HistoryInterval interval
	) {
		if (interval == null) {
			throw DomainExceptions.badRequest("INVALID_INTERVAL", "Parameter 'interval' is required");
		}
		BrokerAccount account = accountService.requireAccount(accountId);
		List<LocalDate> dates = PortfolioHistoryDateGenerator.generate(from, to, interval);

		Instant seriesEnd = EvaluationClock.endOfDayUtc(to);
		List<PortfolioOperation> allOperations = operationRepository.findAllByAccountUpTo(accountId, seriesEnd);

		Instant startAsOf = EvaluationClock.endOfDayUtc(from);
		PortfolioValueResponse startValue = valueCalculator.calculate(
				accountId,
				account.getBaseCurrency(),
				from,
				allOperations,
				startAsOf
		);

		Instant fromExclusive = EvaluationClock.endOfDayUtc(from);
		List<PortfolioHistoryPoint> points = new ArrayList<>(dates.size());
		for (LocalDate date : dates) {
			Instant asOf = EvaluationClock.endOfDayUtc(date);
			PortfolioValueResponse endValue = valueCalculator.calculate(
					accountId,
					account.getBaseCurrency(),
					date,
					allOperations,
					asOf
			);
			List<PortfolioOperation> periodOperations = filterPeriod(allOperations, fromExclusive, asOf);
			PortfolioChangeResponse change = changeCalculator.calculate(startValue, endValue, periodOperations);
			points.add(new PortfolioHistoryPoint(
					date,
					endValue.totalValue(),
					change.netExternalCashFlow(),
					change.investmentResult()
			));
		}

		return new PortfolioHistoryResponse(
				accountId,
				from,
				to,
				interval,
				account.getBaseCurrency(),
				List.copyOf(points)
		);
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
