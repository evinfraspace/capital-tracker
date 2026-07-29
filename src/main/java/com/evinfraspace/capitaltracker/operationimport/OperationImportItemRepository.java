package com.evinfraspace.CapitalTracker.operationimport;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

public interface OperationImportItemRepository extends JpaRepository<OperationImportItem, UUID> {

	List<OperationImportItem> findByBatchIdOrderByRowNumberAsc(UUID batchId);
}
