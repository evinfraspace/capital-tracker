package com.evinfraspace.CapitalTracker.account;

import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

public interface BrokerAccountRepository extends JpaRepository<BrokerAccount, UUID> {
}
