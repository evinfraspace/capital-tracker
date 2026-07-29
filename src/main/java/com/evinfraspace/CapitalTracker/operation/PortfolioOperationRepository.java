package com.evinfraspace.CapitalTracker.operation;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PortfolioOperationRepository extends JpaRepository<PortfolioOperation, UUID> {

	Optional<PortfolioOperation> findByAccountIdAndSourceAndExternalId(
			UUID accountId,
			OperationSource source,
			String externalId
	);

	List<PortfolioOperation> findByAccountIdAndSourceAndExternalIdIn(
			UUID accountId,
			OperationSource source,
			Collection<String> externalIds
	);

	@Query("""
			select o from PortfolioOperation o
			where o.accountId = :accountId
			order by o.occurredAt asc,
			         case when o.sourceOrder is null then 1 else 0 end asc,
			         o.sourceOrder asc,
			         case when o.externalId is null then 1 else 0 end asc,
			         o.externalId asc,
			         o.createdAt asc,
			         o.id asc
			""")
	List<PortfolioOperation> findAllByAccountIdOrdered(@Param("accountId") UUID accountId);

	@Query("""
			select o from PortfolioOperation o
			where o.accountId = :accountId
			  and o.occurredAt <= :asOf
			order by o.occurredAt asc,
			         case when o.sourceOrder is null then 1 else 0 end asc,
			         o.sourceOrder asc,
			         case when o.externalId is null then 1 else 0 end asc,
			         o.externalId asc,
			         o.createdAt asc,
			         o.id asc
			""")
	List<PortfolioOperation> findAllByAccountUpTo(
			@Param("accountId") UUID accountId,
			@Param("asOf") Instant asOf
	);

	@Query("""
			select o from PortfolioOperation o
			where o.accountId = :accountId
			  and o.occurredAt > :fromExclusive
			  and o.occurredAt <= :toInclusive
			order by o.occurredAt asc,
			         case when o.sourceOrder is null then 1 else 0 end asc,
			         o.sourceOrder asc,
			         case when o.externalId is null then 1 else 0 end asc,
			         o.externalId asc,
			         o.createdAt asc,
			         o.id asc
			""")
	List<PortfolioOperation> findAllByAccountInPeriod(
			@Param("accountId") UUID accountId,
			@Param("fromExclusive") Instant fromExclusive,
			@Param("toInclusive") Instant toInclusive
	);

	@Query("""
			select o from PortfolioOperation o
			where (:accountId is null or o.accountId = :accountId)
			  and (:type is null or o.type = :type)
			  and (cast(:fromInclusive as timestamp) is null or o.occurredAt >= :fromInclusive)
			  and (cast(:toInclusive as timestamp) is null or o.occurredAt <= :toInclusive)
			order by o.occurredAt desc,
			         case when o.sourceOrder is null then 1 else 0 end desc,
			         o.sourceOrder desc,
			         case when o.externalId is null then 1 else 0 end desc,
			         o.externalId desc,
			         o.createdAt desc,
			         o.id desc
			""")
	List<PortfolioOperation> search(
			@Param("accountId") UUID accountId,
			@Param("type") OperationType type,
			@Param("fromInclusive") Instant fromInclusive,
			@Param("toInclusive") Instant toInclusive
	);

	long countByAccountId(UUID accountId);
}
