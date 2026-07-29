package com.evinfraspace.CapitalTracker.tinvest.domain;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface TInvestDiscoveredInstrumentRepository extends JpaRepository<TInvestDiscoveredInstrument, UUID> {

	List<TInvestDiscoveredInstrument> findByDiscoveryRunIdOrderByInstrumentUidAsc(UUID discoveryRunId);

	Optional<TInvestDiscoveredInstrument> findByDiscoveryRunIdAndInstrumentUid(UUID discoveryRunId, String instrumentUid);

	List<TInvestDiscoveredInstrument> findByDiscoveryRunIdAndInstrumentUidIn(UUID discoveryRunId, Collection<String> instrumentUids);

	List<TInvestDiscoveredInstrument> findByInstrumentUid(String instrumentUid);

	List<TInvestDiscoveredInstrument> findByInstrumentUidOrderByCreatedAtDescIdDesc(String instrumentUid);

	@Query("""
			SELECT i FROM TInvestDiscoveredInstrument i
			WHERE i.discoveryRunId = :runId
			  AND (:fetchStatus IS NULL OR i.fetchStatus = :fetchStatus)
			  AND (:linked IS NULL OR (:linked = TRUE AND i.linkedInternalInstrumentId IS NOT NULL)
			       OR (:linked = FALSE AND i.linkedInternalInstrumentId IS NULL))
			  AND (:ticker IS NULL OR i.ticker = :ticker)
			  AND (:instrumentUid IS NULL OR i.instrumentUid = :instrumentUid)
			ORDER BY i.instrumentUid ASC
			""")
	Page<TInvestDiscoveredInstrument> search(
			@Param("runId") UUID runId,
			@Param("fetchStatus") InstrumentFetchStatus fetchStatus,
			@Param("linked") Boolean linked,
			@Param("ticker") String ticker,
			@Param("instrumentUid") String instrumentUid,
			Pageable pageable
	);
}
