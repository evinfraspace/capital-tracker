package com.evinfraspace.CapitalTracker.tinvest.domain;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

public interface TInvestDiscoveryRunRepository extends JpaRepository<TInvestDiscoveryRun, UUID> {

	List<TInvestDiscoveryRun> findByIdInOrderByCreatedAtDescIdDesc(Collection<UUID> ids);
}
