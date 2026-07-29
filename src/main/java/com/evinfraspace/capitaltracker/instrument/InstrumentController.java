package com.evinfraspace.CapitalTracker.instrument;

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

import com.evinfraspace.CapitalTracker.instrument.dto.CreateInstrumentRequest;
import com.evinfraspace.CapitalTracker.instrument.dto.InstrumentResponse;

import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/instruments")
public class InstrumentController {

	private final InstrumentService service;

	public InstrumentController(InstrumentService service) {
		this.service = service;
	}

	@PostMapping
	public ResponseEntity<InstrumentResponse> create(@Valid @RequestBody CreateInstrumentRequest request) {
		return ResponseEntity.status(HttpStatus.CREATED).body(service.create(request));
	}

	@GetMapping
	public List<InstrumentResponse> findAll() {
		return service.findAll();
	}

	@GetMapping("/{id}")
	public InstrumentResponse getById(@PathVariable UUID id) {
		return service.getById(id);
	}
}
