package com.evinfraspace.CapitalTracker.instrument;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

public interface InstrumentRepository extends JpaRepository<Instrument, UUID> {

	boolean existsByTickerAndCurrency(String ticker, com.evinfraspace.CapitalTracker.common.CurrencyCode currency);

	Optional<Instrument> findByExternalId(String externalId);
}
