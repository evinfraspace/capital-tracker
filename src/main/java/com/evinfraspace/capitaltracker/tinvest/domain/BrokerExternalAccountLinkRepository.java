package com.evinfraspace.CapitalTracker.tinvest.domain;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

public interface BrokerExternalAccountLinkRepository extends JpaRepository<BrokerExternalAccountLink, UUID> {

	Optional<BrokerExternalAccountLink> findBySourceAndExternalAccountId(
			ExternalBrokerSource source,
			String externalAccountId
	);

	boolean existsBySourceAndExternalAccountId(ExternalBrokerSource source, String externalAccountId);
}
