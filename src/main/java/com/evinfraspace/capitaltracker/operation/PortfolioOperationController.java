package com.evinfraspace.CapitalTracker.operation;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.evinfraspace.CapitalTracker.operation.dto.CreateOperationRequest;
import com.evinfraspace.CapitalTracker.operation.dto.OperationResponse;

import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/operations")
public class PortfolioOperationController {

	private final PortfolioOperationService service;

	public PortfolioOperationController(PortfolioOperationService service) {
		this.service = service;
	}

	@PostMapping
	public ResponseEntity<OperationResponse> create(@Valid @RequestBody CreateOperationRequest request) {
		return ResponseEntity.status(HttpStatus.CREATED).body(service.create(request));
	}

	@GetMapping
	public List<OperationResponse> search(
			@RequestParam(required = false) UUID accountId,
			@RequestParam(required = false) OperationType type,
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to
	) {
		return service.search(accountId, type, from, to);
	}

	@GetMapping("/{id}")
	public OperationResponse getById(@PathVariable UUID id) {
		return service.getById(id);
	}
}
