package com.evinfraspace.CapitalTracker.tinvest.domain;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

public interface TInvestDiscoveredTradeRepository extends JpaRepository<TInvestDiscoveredTrade, UUID> {

	List<TInvestDiscoveredTrade> findByDiscoveredOperationIdOrderBySourceIndexAsc(UUID discoveredOperationId);

	List<TInvestDiscoveredTrade> findByDiscoveredOperationIdInOrderBySourceIndexAsc(Collection<UUID> discoveredOperationIds);

	List<TInvestDiscoveredTrade> findAllByDiscoveredOperationIdInOrderByDiscoveredOperationIdAscSourceIndexAsc(
			Collection<UUID> discoveredOperationIds
	);
}
