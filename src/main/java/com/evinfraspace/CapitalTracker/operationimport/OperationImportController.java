package com.evinfraspace.CapitalTracker.operationimport;

import java.time.Instant;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.evinfraspace.CapitalTracker.common.error.DomainExceptions;
import com.evinfraspace.CapitalTracker.operation.OperationSource;
import com.evinfraspace.CapitalTracker.operationimport.dto.ImportBatchResponse;
import com.evinfraspace.CapitalTracker.operationimport.dto.ImportPreviewRequest;
import com.evinfraspace.CapitalTracker.operationimport.dto.OperationImportBatchSummary;

import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/operation-imports")
public class OperationImportController {

	private static final int DEFAULT_PAGE_SIZE = 20;
	private static final int MAX_PAGE_SIZE = 100;

	private final OperationImportService importService;

	public OperationImportController(OperationImportService importService) {
		this.importService = importService;
	}

	@PostMapping("/preview")
	public ImportBatchResponse preview(@Valid @RequestBody ImportPreviewRequest request) {
		return importService.preview(GenericJsonImportAdapter.toNormalized(request));
	}

	@GetMapping("/{batchId}")
	public ImportBatchResponse get(@PathVariable UUID batchId) {
		return importService.getById(batchId);
	}

	@PostMapping("/{batchId}/confirm")
	public ResponseEntity<ImportBatchResponse> confirm(@PathVariable UUID batchId) {
		ImportBatchResponse response = importService.confirm(batchId);
		if (response.status() == ImportBatchStatus.CONFIRMED) {
			return ResponseEntity.ok(response);
		}
		return ResponseEntity.status(HttpStatus.CONFLICT).body(response);
	}

	@PostMapping("/{batchId}/cancel")
	public ImportBatchResponse cancel(@PathVariable UUID batchId) {
		return importService.cancel(batchId);
	}

	/**
	 * Paginated summaries without item rows. Default {@code size=20}, maximum {@code size=100}.
	 */
	@GetMapping
	public Page<OperationImportBatchSummary> list(
			@RequestParam(required = false) UUID accountId,
			@RequestParam(required = false) OperationSource source,
			@RequestParam(required = false) ImportBatchStatus status,
			@RequestParam(required = false) Instant createdFrom,
			@RequestParam(required = false) Instant createdTo,
			@RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "20") int size
	) {
		if (page < 0) {
			throw DomainExceptions.badRequest("INVALID_PAGE", "page must be >= 0");
		}
		if (size < 1 || size > MAX_PAGE_SIZE) {
			throw DomainExceptions.badRequest(
					"INVALID_PAGE_SIZE",
					"size must be between 1 and " + MAX_PAGE_SIZE + " (default " + DEFAULT_PAGE_SIZE + ")"
			);
		}
		return importService.searchSummaries(
				accountId,
				source,
				status,
				createdFrom,
				createdTo,
				PageRequest.of(page, size)
		);
	}
}
