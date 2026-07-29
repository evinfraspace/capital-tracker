package com.evinfraspace.CapitalTracker.account;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.evinfraspace.CapitalTracker.account.dto.AccountResponse;
import com.evinfraspace.CapitalTracker.account.dto.CreateAccountRequest;
import com.evinfraspace.CapitalTracker.common.error.DomainExceptions;

@Service
public class BrokerAccountService {

	private final BrokerAccountRepository repository;

	public BrokerAccountService(BrokerAccountRepository repository) {
		this.repository = repository;
	}

	@Transactional
	public AccountResponse create(CreateAccountRequest request) {
		BrokerAccount account = new BrokerAccount(
				UUID.randomUUID(),
				request.name().trim(),
				request.broker(),
				request.baseCurrency(),
				Instant.now()
		);
		return AccountResponse.from(repository.save(account));
	}

	@Transactional(readOnly = true)
	public List<AccountResponse> findAll() {
		return repository.findAll().stream().map(AccountResponse::from).toList();
	}

	@Transactional(readOnly = true)
	public AccountResponse getById(UUID id) {
		return AccountResponse.from(requireAccount(id));
	}

	@Transactional(readOnly = true)
	public BrokerAccount requireAccount(UUID id) {
		return repository.findById(id)
				.orElseThrow(() -> DomainExceptions.notFound("Broker account not found: " + id));
	}

	/**
	 * Loads the account with a row-level pessimistic write lock for the current transaction.
	 * Serializes concurrent operation creates on the same account without distributed locks.
	 */
	@Transactional
	public BrokerAccount requireAccountForUpdate(UUID id) {
		return repository.findByIdForUpdate(id)
				.orElseThrow(() -> DomainExceptions.notFound("Broker account not found: " + id));
	}

	@Transactional(readOnly = true)
	public Map<UUID, String> namesByIds(Collection<UUID> ids) {
		if (ids == null || ids.isEmpty()) {
			return Map.of();
		}
		return repository.findAllById(ids).stream()
				.collect(Collectors.toMap(BrokerAccount::getId, BrokerAccount::getName, (a, b) -> a));
	}
}
