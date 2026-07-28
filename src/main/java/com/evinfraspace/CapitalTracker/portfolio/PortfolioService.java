package com.evinfraspace.CapitalTracker.portfolio;

import java.time.Instant;
import java.time.LocalDate;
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
}
