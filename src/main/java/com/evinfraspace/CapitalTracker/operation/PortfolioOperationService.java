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
import com.evinfraspace.CapitalTracker.portfolio.PortfolioTimelineValidator;

@Service
public class PortfolioOperationService {

	private final PortfolioOperationRepository repository;
	private final BrokerAccountService accountService;
	private final InstrumentService instrumentService;
	private final PortfolioTimelineValidator timelineValidator;

	public PortfolioOperationService(
			PortfolioOperationRepository repository,
			BrokerAccountService accountService,
			InstrumentService instrumentService,
			PortfolioTimelineValidator timelineValidator
	) {
		this.repository = repository;
		this.accountService = accountService;
		this.instrumentService = instrumentService;
		this.timelineValidator = timelineValidator;
	}

	/**
	 * Creates an operation after locking the account row (pessimistic write) so concurrent creates
	 * for the same account serialize: both run full-timeline validation against a consistent snapshot.
	 */
	@Transactional
	public OperationResponse create(CreateOperationRequest request) {
		OperationValidator.validate(request);

		BrokerAccount account = accountService.requireAccountForUpdate(request.accountId());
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

		OperationSource requested = request.source();
		if (requested != null && requested != OperationSource.MANUAL) {
			throw DomainExceptions.badRequest(
					"INVALID_OPERATION_SOURCE",
					"Manual operation API only accepts MANUAL source; broker sources require import adapters"
			);
		}
		OperationSource source = OperationSource.MANUAL;
		String externalId = blankToNull(request.externalId());
		if (externalId != null
				&& repository.findByAccountIdAndSourceAndExternalId(account.getId(), source, externalId).isPresent()) {
			throw DomainExceptions.conflict(
					"OPERATION_EXTERNAL_ID_EXISTS",
					"Operation externalId already exists for account and source: " + externalId
			);
		}

		BigDecimal fee = request.fee() == null ? MoneyMath.zeroMoney() : MoneyMath.money(request.fee());
		BigDecimal amount = OperationValidator.resolveAmount(request);
		BigDecimal quantity = request.quantity() == null ? null : MoneyMath.quantity(request.quantity());
		BigDecimal unitPrice = request.unitPrice() == null ? null : MoneyMath.price(request.unitPrice());

		Instant createdAt = Instant.now();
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
				source,
				createdAt
		);

		List<PortfolioOperation> existing = repository.findAllByAccountIdOrdered(account.getId());
		timelineValidator.validateAfterInsert(account.getId(), existing, operation);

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
