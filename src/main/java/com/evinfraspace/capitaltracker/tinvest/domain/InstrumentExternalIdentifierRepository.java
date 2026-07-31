package com.evinfraspace.CapitalTracker.tinvest.domain;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

public interface InstrumentExternalIdentifierRepository extends JpaRepository<InstrumentExternalIdentifier, UUID> {

	Optional<InstrumentExternalIdentifier> findBySourceAndIdentifierTypeAndIdentifierValue(
			ExternalBrokerSource source,
			ExternalIdentifierType identifierType,
			String identifierValue
	);

	List<InstrumentExternalIdentifier> findBySourceAndIdentifierTypeAndIdentifierValueIn(
			ExternalBrokerSource source,
			ExternalIdentifierType identifierType,
			Iterable<String> identifierValues
	);

	boolean existsBySourceAndIdentifierTypeAndIdentifierValue(
			ExternalBrokerSource source,
			ExternalIdentifierType identifierType,
			String identifierValue
	);

	List<InstrumentExternalIdentifier> findByInstrumentId(UUID instrumentId);

	List<InstrumentExternalIdentifier> findBySourceAndIdentifierType(
			ExternalBrokerSource source,
			ExternalIdentifierType identifierType
	);
}
