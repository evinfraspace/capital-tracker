package com.evinfraspace.CapitalTracker.tinvest.domain;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface TInvestDiscoveredOperationRepository extends JpaRepository<TInvestDiscoveredOperation, UUID> {

	List<TInvestDiscoveredOperation> findByDiscoveryRunIdOrderByRowNumberAsc(UUID discoveryRunId);

	List<TInvestDiscoveredOperation> findByInstrumentUid(String instrumentUid);

	@Query("""
			SELECT o FROM TInvestDiscoveredOperation o
			WHERE o.discoveryRunId = :runId
			  AND (:operationType IS NULL OR o.operationType = :operationType)
			  AND (:mappingStatus IS NULL OR o.mappingStatus = :mappingStatus)
			  AND (:instrumentUid IS NULL OR o.instrumentUid = :instrumentUid)
			  AND (:currency IS NULL OR o.currency = :currency)
			  AND (cast(:from as timestamp) is null or o.occurredAt >= :from)
			  AND (cast(:to as timestamp) is null or o.occurredAt <= :to)
			ORDER BY o.rowNumber ASC
			""")
	Page<TInvestDiscoveredOperation> search(
			@Param("runId") UUID runId,
			@Param("operationType") String operationType,
			@Param("mappingStatus") MappingStatus mappingStatus,
			@Param("instrumentUid") String instrumentUid,
			@Param("currency") String currency,
			@Param("from") Instant from,
			@Param("to") Instant to,
			Pageable pageable
	);

	@Query("""
			SELECT o.operationType, o.mappingStatus, o.suggestedCapitalTrackerType, COUNT(o),
			       MIN(o.mappingMessage)
			FROM TInvestDiscoveredOperation o
			WHERE o.discoveryRunId = :runId
			GROUP BY o.operationType, o.mappingStatus, o.suggestedCapitalTrackerType
			ORDER BY COUNT(o) DESC, o.operationType ASC
			""")
	List<Object[]> aggregateByType(@Param("runId") UUID runId);

	@Query("""
			SELECT o.instrumentUid, COUNT(o)
			FROM TInvestDiscoveredOperation o
			WHERE o.discoveryRunId = :runId
			  AND o.instrumentUid IS NOT NULL
			  AND o.instrumentUid <> ''
			GROUP BY o.instrumentUid
			""")
	List<Object[]> countGroupedByInstrumentUid(@Param("runId") UUID runId);

	long countByDiscoveryRunIdAndMappingStatus(UUID discoveryRunId, MappingStatus mappingStatus);

	long countByDiscoveryRunIdAndMappingStatusIn(UUID discoveryRunId, Collection<MappingStatus> statuses);
}
