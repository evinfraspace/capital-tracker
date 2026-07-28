package com.evinfraspace.CapitalTracker.operation;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.evinfraspace.CapitalTracker.account.BrokerAccount;
import com.evinfraspace.CapitalTracker.account.BrokerAccountService;
import com.evinfraspace.CapitalTracker.common.MoneyMath;
import com.evinfraspace.CapitalTracker.common.error.DomainExceptions;
import com.evinfraspace.CapitalTracker.instrument.Instrument;
import com.evinfraspace.CapitalTracker.instrument.InstrumentService;
import com.evinfraspace.CapitalTracker.operation.dto.CreateOperationRequest;
import com.evinfraspace.CapitalTracker.operation.dto.OperationResponse;
import com.evinfraspace.CapitalTracker.portfolio.PositionCalculator;

@Service
public class PortfolioOperationService {

	private final PortfolioOperationRepository repository;
	private final BrokerAccountService accountService;
	private final InstrumentService instrumentService;
	private final PositionCalculator positionCalculator;

	public PortfolioOperationService(
			PortfolioOperationRepository repository,
			BrokerAccountService accountService,
			InstrumentService instrumentService,
			PositionCalculator positionCalculator
	) {
		this.repository = repository;
		this.accountService = accountService;
		this.instrumentService = instrumentService;
		this.positionCalculator = positionCalculator;
	}

	@Transactional
	public OperationResponse create(CreateOperationRequest request) {
		OperationValidator.validate(request);

		BrokerAccount account = accountService.requireAccount(request.accountId());
		if (request.currency() != account.getBaseCurrency()) {
			throw DomainExceptions.currencyMismatch(
					"Operation currency " + request.currency()
							+ " does not match account base currency " + account.getBaseCurrency()
			);
		}

		Instrument instrument = null;
		if (request.instrumentId() != null) {
			instrument = instrumentService.requireInstrument(request.instrumentId());
			if (instrument.getCurrency() != account.getBaseCurrency()) {
				throw DomainExceptions.currencyMismatch(
						"Instrument currency " + instrument.getCurrency()
								+ " does not match account base currency " + account.getBaseCurrency()
				);
			}
		}

		String externalId = blankToNull(request.externalId());
		if (externalId != null
				&& repository.findByAccountIdAndExternalId(account.getId(), externalId).isPresent()) {
			throw DomainExceptions.conflict(
					"OPERATION_EXTERNAL_ID_EXISTS",
					"Operation externalId already exists for account: " + externalId
			);
		}

		BigDecimal fee = request.fee() == null ? MoneyMath.zeroMoney() : MoneyMath.money(request.fee());
		BigDecimal amount = MoneyMath.money(request.amount());
		BigDecimal quantity = request.quantity() == null ? null : MoneyMath.quantity(request.quantity());
		BigDecimal unitPrice = request.unitPrice() == null ? null : MoneyMath.price(request.unitPrice());

		if (OperationValidator.affectsPosition(request.type())
				&& (request.type() == OperationType.SELL || request.type() == OperationType.REDEMPTION)) {
			List<PortfolioOperation> history = repository.findAllByAccountUpTo(
					account.getId(),
					request.occurredAt()
			);
			BigDecimal available = positionCalculator.quantityAt(
					history,
					instrument.getId(),
					request.occurredAt()
			);
			if (available.compareTo(quantity) < 0) {
				throw DomainExceptions.insufficientPosition(
						"Cannot " + request.type() + " " + quantity
								+ " of instrument " + instrument.getId()
								+ ": available quantity is " + available
				);
			}
		}

		PortfolioOperation operation = new PortfolioOperation(
				UUID.randomUUID(),
				account.getId(),
				instrument == null ? null : instrument.getId(),
				request.occurredAt(),
				request.type(),
				quantity,
				unitPrice,
				amount,
				fee,
				request.currency(),
				externalId,
				request.source() == null ? OperationSource.MANUAL : request.source(),
				Instant.now()
		);
		return OperationResponse.from(repository.save(operation));
	}

	@Transactional(readOnly = true)
	public OperationResponse getById(UUID id) {
		return OperationResponse.from(requireOperation(id));
	}

	@Transactional(readOnly = true)
	public List<OperationResponse> search(
			UUID accountId,
			OperationType type,
			Instant from,
			Instant to
	) {
		return repository.search(accountId, type, from, to).stream()
				.map(OperationResponse::from)
				.toList();
	}

	@Transactional(readOnly = true)
	public PortfolioOperation requireOperation(UUID id) {
		return repository.findById(id)
				.orElseThrow(() -> DomainExceptions.notFound("Operation not found: " + id));
	}

	private static String blankToNull(String value) {
		if (value == null || value.isBlank()) {
			return null;
		}
		return value.trim();
	}
}
