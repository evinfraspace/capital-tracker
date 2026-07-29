package com.evinfraspace.CapitalTracker.account;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import jakarta.persistence.LockModeType;

public interface BrokerAccountRepository extends JpaRepository<BrokerAccount, UUID> {

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select a from BrokerAccount a where a.id = :id")
	Optional<BrokerAccount> findByIdForUpdate(@Param("id") UUID id);
}
