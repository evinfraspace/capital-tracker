package com.evinfraspace.CapitalTracker.operationimport;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.evinfraspace.CapitalTracker.operation.OperationSource;

import jakarta.persistence.LockModeType;

public interface OperationImportBatchRepository extends JpaRepository<OperationImportBatch, UUID> {

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select b from OperationImportBatch b where b.id = :id")
	Optional<OperationImportBatch> findByIdForUpdate(@Param("id") UUID id);

	@Query("""
			select b from OperationImportBatch b
			where (:accountId is null or b.accountId = :accountId)
			  and (:source is null or b.source = :source)
			  and (:status is null or b.status = :status)
			  and (cast(:createdFrom as timestamp) is null or b.createdAt >= :createdFrom)
			  and (cast(:createdTo as timestamp) is null or b.createdAt <= :createdTo)
			order by b.createdAt desc, b.id desc
			""")
	Page<OperationImportBatch> search(
			@Param("accountId") UUID accountId,
			@Param("source") OperationSource source,
			@Param("status") ImportBatchStatus status,
			@Param("createdFrom") Instant createdFrom,
			@Param("createdTo") Instant createdTo,
			Pageable pageable
	);
}
