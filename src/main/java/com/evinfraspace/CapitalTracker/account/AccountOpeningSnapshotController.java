package com.evinfraspace.CapitalTracker.account;

import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.evinfraspace.CapitalTracker.account.dto.OpeningSnapshotResponse;
import com.evinfraspace.CapitalTracker.account.dto.UpsertOpeningSnapshotRequest;

import jakarta.validation.Valid;

/**
 * Opening snapshot REST API.
 *
 * <p>GET returns {@code 204 No Content} when the account exists but has no snapshot.
 * Absence of an optional snapshot is not a missing resource (the account path is valid).
 */
@RestController
@RequestMapping("/api/accounts/{accountId}/opening-snapshot")
public class AccountOpeningSnapshotController {

	private final AccountOpeningSnapshotService service;

	public AccountOpeningSnapshotController(AccountOpeningSnapshotService service) {
		this.service = service;
	}

	@GetMapping
	public ResponseEntity<OpeningSnapshotResponse> get(@PathVariable UUID accountId) {
		return service.findByAccountId(accountId)
				.map(ResponseEntity::ok)
				.orElseGet(() -> ResponseEntity.noContent().build());
	}

	@PutMapping
	public OpeningSnapshotResponse createOrReplace(
			@PathVariable UUID accountId,
			@Valid @RequestBody UpsertOpeningSnapshotRequest request
	) {
		return service.createOrReplace(accountId, request);
	}

	@DeleteMapping
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void delete(@PathVariable UUID accountId) {
		service.delete(accountId);
	}
}
