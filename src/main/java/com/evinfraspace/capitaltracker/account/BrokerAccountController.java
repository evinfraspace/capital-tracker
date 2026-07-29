package com.evinfraspace.CapitalTracker.account;

import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.evinfraspace.CapitalTracker.account.dto.AccountResponse;
import com.evinfraspace.CapitalTracker.account.dto.CreateAccountRequest;

import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/accounts")
public class BrokerAccountController {

	private final BrokerAccountService service;

	public BrokerAccountController(BrokerAccountService service) {
		this.service = service;
	}

	@PostMapping
	public ResponseEntity<AccountResponse> create(@Valid @RequestBody CreateAccountRequest request) {
		return ResponseEntity.status(HttpStatus.CREATED).body(service.create(request));
	}

	@GetMapping
	public List<AccountResponse> findAll() {
		return service.findAll();
	}

	@GetMapping("/{id}")
	public AccountResponse getById(@PathVariable UUID id) {
		return service.getById(id);
	}
}
