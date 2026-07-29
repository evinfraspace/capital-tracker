package com.evinfraspace.CapitalTracker.operation;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.evinfraspace.CapitalTracker.account.BrokerAccount;
import com.evinfraspace.CapitalTracker.account.BrokerAccountService;
import com.evinfraspace.CapitalTracker.account.AccountOpeningSnapshotService;
import com.evinfraspace.CapitalTracker.common.error.DomainExceptions;
import com.evinfraspace.CapitalTracker.instrument.Instrument;
import com.evinfraspace.CapitalTracker.instrument.InstrumentService;
import com.evinfraspace.CapitalTracker.operation.dto.CreateOperationRequest;
import com.evinfraspace.CapitalTracker.operation.dto.OperationResponse;
import com.evinfraspace.CapitalTracker.portfolio.OpeningPortfolioState;
import com.evinfraspace.CapitalTracker.portfolio.PortfolioTimelineValidator;

@Service
public class PortfolioOperationService {

	private final PortfolioOperationRepository repository;
	private final BrokerAccountService accountService;
	private final AccountOpeningSnapshotService openingSnapshotService;
	private final InstrumentService instrumentService;
	private final PortfolioTimelineValidator timelineValidator;

	public PortfolioOperationService(
			PortfolioOperationRepository repository,
			BrokerAccountService accountService,
			AccountOpeningSnapshotService openingSnapshotService,
			InstrumentService instrumentService,
			PortfolioTimelineValidator timelineValidator
	) {
		this.repository = repository;
		this.accountService = accountService;
		this.openingSnapshotService = openingSnapshotService;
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

		Instrument instrument = null;
		if (request.instrumentId() != null) {
			instrument = instrumentService.requireInstrument(request.instrumentId());
		}
		validateOperationCurrency(request, instrument);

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

		NormalizedOperationMoney money = OperationMonetaryNormalizer.normalize(request);

		Instant createdAt = Instant.now();
		PortfolioOperation operation = new PortfolioOperation(
				UUID.randomUUID(),
				account.getId(),
				instrument == null ? null : instrument.getId(),
				request.occurredAt(),
				request.type(),
				money.quantity(),
				money.unitPrice(),
				money.amount(),
				money.accruedInterest(),
				money.settlementAmount(),
				money.fee(),
				request.currency(),
				externalId,
				null,
				source,
				createdAt,
				null,
				null
		);

		List<PortfolioOperation> existing = repository.findAllByAccountIdOrdered(account.getId());
		OpeningPortfolioState opening = openingSnapshotService.loadOpeningState(account.getId());
		timelineValidator.validateAfterInsert(account.getId(), opening, existing, operation);

		return OperationResponse.from(repository.save(operation));
	}

	/**
	 * Instrument-linked types must use the instrument currency. Cash-only types (and FEE with
	 * optional instrument context) may use any supported currency. Account {@code baseCurrency}
	 * is reporting currency only and is not enforced here.
	 */
	public static void validateOperationCurrency(CreateOperationRequest request, Instrument instrument) {
		OperationType type = request.type();
		if (OperationValidator.requiresInstrument(type)) {
			if (instrument == null) {
				return;
			}
			if (request.currency() != instrument.getCurrency()) {
				throw DomainExceptions.instrumentCurrencyMismatch(
						"Operation currency " + request.currency()
								+ " does not match instrument currency " + instrument.getCurrency()
								+ " for operation type " + type
				);
			}
			return;
		}
		// FEE with instrumentId: currency may differ from instrument (broker commission currency).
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
