package com.evinfraspace.CapitalTracker.web;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.stereotype.Component;

import com.evinfraspace.CapitalTracker.account.BrokerAccount;
import com.evinfraspace.CapitalTracker.account.BrokerAccountRepository;
import com.evinfraspace.CapitalTracker.instrument.Instrument;
import com.evinfraspace.CapitalTracker.instrument.InstrumentRepository;
import com.evinfraspace.CapitalTracker.operation.dto.OperationResponse;
import com.evinfraspace.CapitalTracker.portfolio.CashFlowRules;
import com.evinfraspace.CapitalTracker.portfolio.dto.PositionValueDto;
import com.evinfraspace.CapitalTracker.portfolio.dto.PortfolioValueResponse;

@Component
public class PortfolioUiMapper {

	private final BrokerAccountRepository accountRepository;
	private final InstrumentRepository instrumentRepository;
	private final AppDateTimeSupport dateTimeSupport;

	public PortfolioUiMapper(
			BrokerAccountRepository accountRepository,
			InstrumentRepository instrumentRepository,
			AppDateTimeSupport dateTimeSupport
	) {
		this.accountRepository = accountRepository;
		this.instrumentRepository = instrumentRepository;
		this.dateTimeSupport = dateTimeSupport;
	}

	public List<OperationView> toOperationViews(List<OperationResponse> operations) {
		if (operations == null || operations.isEmpty()) {
			return List.of();
		}

		Set<UUID> accountIds = new HashSet<>();
		Set<UUID> instrumentIds = new HashSet<>();
		for (OperationResponse op : operations) {
			accountIds.add(op.accountId());
			if (op.instrumentId() != null) {
				instrumentIds.add(op.instrumentId());
			}
		}

		Map<UUID, BrokerAccount> accounts = accountRepository.findAllById(accountIds).stream()
				.collect(Collectors.toMap(BrokerAccount::getId, Function.identity()));
		Map<UUID, Instrument> instruments = instrumentIds.isEmpty()
				? Map.of()
				: instrumentRepository.findAllById(instrumentIds).stream()
						.collect(Collectors.toMap(Instrument::getId, Function.identity()));

		List<OperationView> views = new ArrayList<>(operations.size());
		for (OperationResponse op : operations) {
			BrokerAccount account = accounts.get(op.accountId());
			Instrument instrument = op.instrumentId() == null ? null : instruments.get(op.instrumentId());
			views.add(new OperationView(
					op.id(),
					dateTimeSupport.toLocalDateTime(op.occurredAt()),
					op.type(),
					account != null ? account.getName() : "—",
					account != null ? account.getBroker() : null,
					instrument != null ? instrument.getTicker() : null,
					instrument != null ? instrument.getName() : null,
					op.quantity(),
					op.unitPrice(),
					op.amount(),
					op.accruedInterest(),
					op.settlementAmount(),
					op.fee(),
					CashFlowRules.cashDelta(op.type(), op.settlementAmount(), op.fee()),
					op.currency(),
					op.externalId(),
					op.source()
			));
		}
		return List.copyOf(views);
	}

	public List<PositionView> toPositionViews(PortfolioValueResponse endValue) {
		if (endValue == null || endValue.positions().isEmpty()) {
			return List.of();
		}

		Set<UUID> instrumentIds = endValue.positions().stream()
				.map(PositionValueDto::instrumentId)
				.collect(Collectors.toCollection(HashSet::new));
		Map<UUID, Instrument> instruments = instrumentRepository.findAllById(instrumentIds).stream()
				.collect(Collectors.toMap(Instrument::getId, Function.identity(), (a, b) -> a, HashMap::new));

		List<PositionView> views = new ArrayList<>(endValue.positions().size());
		for (PositionValueDto position : endValue.positions()) {
			Instrument instrument = instruments.get(position.instrumentId());
			views.add(new PositionView(
					position.ticker(),
					instrument != null ? instrument.getName() : "—",
					instrument != null ? instrument.getType() : null,
					position.quantity(),
					position.marketPrice(),
					position.marketPriceDate(),
					position.marketValue(),
					position.currency() != null
							? position.currency()
							: (instrument != null ? instrument.getCurrency() : endValue.reportingCurrency())
			));
		}
		return List.copyOf(views);
	}
}
