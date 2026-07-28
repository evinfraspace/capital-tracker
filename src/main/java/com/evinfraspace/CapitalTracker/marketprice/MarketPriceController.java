package com.evinfraspace.CapitalTracker.marketprice;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.evinfraspace.CapitalTracker.marketprice.dto.CreateMarketPriceRequest;
import com.evinfraspace.CapitalTracker.marketprice.dto.MarketPriceResponse;

import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/market-prices")
public class MarketPriceController {

	private final MarketPriceService service;

	public MarketPriceController(MarketPriceService service) {
		this.service = service;
	}

	@PostMapping
	public ResponseEntity<MarketPriceResponse> create(@Valid @RequestBody CreateMarketPriceRequest request) {
		return ResponseEntity.status(HttpStatus.CREATED).body(service.create(request));
	}

	@GetMapping
	public List<MarketPriceResponse> search(
			@RequestParam(required = false) UUID instrumentId,
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to
	) {
		return service.search(instrumentId, from, to);
	}
}
