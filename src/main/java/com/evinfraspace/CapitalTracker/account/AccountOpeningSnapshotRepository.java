package com.evinfraspace.CapitalTracker.account;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AccountOpeningSnapshotRepository extends JpaRepository<AccountOpeningSnapshot, UUID> {

	@EntityGraph(attributePaths = {"cashBalances", "positions"})
	Optional<AccountOpeningSnapshot> findByBrokerAccountId(UUID brokerAccountId);

	boolean existsByBrokerAccountId(UUID brokerAccountId);

	void deleteByBrokerAccountId(UUID brokerAccountId);
}
