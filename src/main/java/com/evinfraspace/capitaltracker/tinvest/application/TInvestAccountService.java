package com.evinfraspace.CapitalTracker.tinvest.application;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.evinfraspace.CapitalTracker.account.BrokerAccount;
import com.evinfraspace.CapitalTracker.account.BrokerAccountService;
import com.evinfraspace.CapitalTracker.common.error.DomainException;
import com.evinfraspace.CapitalTracker.common.error.DomainExceptions;
import com.evinfraspace.CapitalTracker.tinvest.TInvestErrorCodes;
import com.evinfraspace.CapitalTracker.tinvest.domain.BrokerExternalAccountLink;
import com.evinfraspace.CapitalTracker.tinvest.domain.BrokerExternalAccountLinkRepository;
import com.evinfraspace.CapitalTracker.tinvest.domain.ExternalBrokerSource;
import com.evinfraspace.CapitalTracker.tinvest.domain.TInvestAccountData;
import com.evinfraspace.CapitalTracker.tinvest.domain.TInvestGateway;
import com.evinfraspace.CapitalTracker.tinvest.dto.LinkExternalAccountRequest;
import com.evinfraspace.CapitalTracker.tinvest.dto.TInvestAccountResponse;

@Service
public class TInvestAccountService {

	private final TInvestGateway gateway;
	private final BrokerExternalAccountLinkRepository linkRepository;
	private final BrokerAccountService accountService;

	public TInvestAccountService(
			TInvestGateway gateway,
			BrokerExternalAccountLinkRepository linkRepository,
			BrokerAccountService accountService
	) {
		this.gateway = gateway;
		this.linkRepository = linkRepository;
		this.accountService = accountService;
	}

	@Transactional(readOnly = true)
	public List<TInvestAccountResponse> listAccounts() {
		List<TInvestAccountData> accounts = gateway.getAccounts();
		List<String> externalIds = accounts.stream().map(TInvestAccountData::externalAccountId).toList();
		Map<String, BrokerExternalAccountLink> links = linkRepository.findAll().stream()
				.filter(link -> link.getSource() == ExternalBrokerSource.T_INVESTMENTS)
				.filter(link -> externalIds.contains(link.getExternalAccountId()) || externalIds.isEmpty())
				.collect(Collectors.toMap(BrokerExternalAccountLink::getExternalAccountId, link -> link, (a, b) -> a));

		List<UUID> internalIds = links.values().stream().map(BrokerExternalAccountLink::getInternalAccountId).distinct().toList();
		Map<UUID, String> names = accountService.namesByIds(internalIds);

		List<TInvestAccountResponse> result = new ArrayList<>();
		for (TInvestAccountData account : accounts) {
			BrokerExternalAccountLink link = links.get(account.externalAccountId());
			UUID linkedId = link == null ? null : link.getInternalAccountId();
			result.add(new TInvestAccountResponse(
					account.externalAccountId(),
					account.name(),
					account.type(),
					account.status(),
					account.openedAt(),
					account.closedAt(),
					account.apiAvailable(),
					account.accessLevel(),
					linkedId,
					linkedId == null ? null : names.get(linkedId)
			));
		}
		return result;
	}

	@Transactional
	public TInvestAccountResponse linkAccount(LinkExternalAccountRequest request) {
		String externalId = request.externalAccountId().trim();
		BrokerAccount internal = accountService.requireAccount(request.internalAccountId());

		boolean known = gateway.getAccounts().stream()
				.anyMatch(account -> externalId.equals(account.externalAccountId()));
		if (!known) {
			throw new DomainException(
					TInvestErrorCodes.T_INVEST_ACCOUNT_NOT_FOUND,
					"Unknown T-Invest account: " + externalId,
					404
			);
		}

		if (linkRepository.existsBySourceAndExternalAccountId(ExternalBrokerSource.T_INVESTMENTS, externalId)) {
			throw DomainExceptions.conflict(
					TInvestErrorCodes.T_INVEST_ACCOUNT_LINK_EXISTS,
					"External T-Invest account already linked: " + externalId
			);
		}

		try {
			linkRepository.save(new BrokerExternalAccountLink(
					UUID.randomUUID(),
					ExternalBrokerSource.T_INVESTMENTS,
					externalId,
					internal.getId(),
					Instant.now()
			));
		}
		catch (DataIntegrityViolationException ex) {
			throw DomainExceptions.conflict(
					TInvestErrorCodes.T_INVEST_ACCOUNT_LINK_EXISTS,
					"External T-Invest account already linked: " + externalId
			);
		}

		return listAccounts().stream()
				.filter(account -> externalId.equals(account.externalAccountId()))
				.findFirst()
				.orElseThrow(() -> DomainExceptions.notFound("Linked account not found after save"));
	}
}
