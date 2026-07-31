package com.evinfraspace.CapitalTracker.tinvest;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.evinfraspace.CapitalTracker.tinvest.application.TInvestAccountService;
import com.evinfraspace.CapitalTracker.tinvest.application.TInvestDiscoveryService;
import com.evinfraspace.CapitalTracker.tinvest.application.TInvestImportService;
import com.evinfraspace.CapitalTracker.tinvest.application.TInvestInstrumentLinkService;
import com.evinfraspace.CapitalTracker.tinvest.application.TInvestMarketPriceSyncService;
import com.evinfraspace.CapitalTracker.tinvest.application.TInvestStatusService;
import com.evinfraspace.CapitalTracker.tinvest.domain.InstrumentFetchStatus;
import com.evinfraspace.CapitalTracker.tinvest.domain.MappingStatus;
import com.evinfraspace.CapitalTracker.tinvest.dto.CreateDiscoveryRunRequest;
import com.evinfraspace.CapitalTracker.tinvest.dto.DiscoveredInstrumentResponse;
import com.evinfraspace.CapitalTracker.tinvest.dto.DiscoveredOperationResponse;
import com.evinfraspace.CapitalTracker.tinvest.dto.DiscoveryRunResponse;
import com.evinfraspace.CapitalTracker.tinvest.dto.InstrumentLinkReclassifyResponse;
import com.evinfraspace.CapitalTracker.tinvest.dto.LinkExternalAccountRequest;
import com.evinfraspace.CapitalTracker.tinvest.dto.LinkInstrumentRequest;
import com.evinfraspace.CapitalTracker.tinvest.dto.OperationTypeSummaryResponse;
import com.evinfraspace.CapitalTracker.tinvest.dto.SyncMarketPricesRequest;
import com.evinfraspace.CapitalTracker.tinvest.dto.SyncMarketPricesResponse;
import com.evinfraspace.CapitalTracker.tinvest.dto.TInvestAccountResponse;
import com.evinfraspace.CapitalTracker.tinvest.dto.TInvestImportPreviewResponse;
import com.evinfraspace.CapitalTracker.tinvest.dto.TInvestStatusResponse;
import com.evinfraspace.CapitalTracker.tinvest.dto.UnresolvedInstrumentResponse;

import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/t-invest")
@Validated
public class TInvestController {

	private final TInvestStatusService statusService;
	private final TInvestAccountService accountService;
	private final TInvestDiscoveryService discoveryService;
	private final TInvestInstrumentLinkService instrumentLinkService;
	private final TInvestImportService importService;
	private final TInvestMarketPriceSyncService marketPriceSyncService;

	public TInvestController(
			TInvestStatusService statusService,
			TInvestAccountService accountService,
			TInvestDiscoveryService discoveryService,
			TInvestInstrumentLinkService instrumentLinkService,
			TInvestImportService importService,
			TInvestMarketPriceSyncService marketPriceSyncService
	) {
		this.statusService = statusService;
		this.accountService = accountService;
		this.discoveryService = discoveryService;
		this.instrumentLinkService = instrumentLinkService;
		this.importService = importService;
		this.marketPriceSyncService = marketPriceSyncService;
	}

	@GetMapping("/status")
	public TInvestStatusResponse status() {
		return statusService.status();
	}

	@GetMapping("/accounts")
	public List<TInvestAccountResponse> accounts() {
		return accountService.listAccounts();
	}

	@PostMapping("/account-links")
	public TInvestAccountResponse linkAccount(@Valid @RequestBody LinkExternalAccountRequest request) {
		return accountService.linkAccount(request);
	}

	@PostMapping("/instrument-links")
	public InstrumentLinkReclassifyResponse linkInstrument(@Valid @RequestBody LinkInstrumentRequest request) {
		return instrumentLinkService.linkAndReclassify(request).reclassify();
	}

	@PostMapping("/discovery-runs")
	public DiscoveryRunResponse createDiscoveryRun(@Valid @RequestBody CreateDiscoveryRunRequest request) {
		return discoveryService.runDiscovery(request);
	}

	@PostMapping("/discovery-runs/{runId}/import-preview")
	public TInvestImportPreviewResponse previewImport(@PathVariable UUID runId) {
		return TInvestImportPreviewResponse.from(importService.previewDiscoveryRun(runId));
	}

	@PostMapping("/market-prices/sync")
	public SyncMarketPricesResponse syncMarketPrices(@Valid @RequestBody SyncMarketPricesRequest request) {
		return marketPriceSyncService.sync(request);
	}

	@GetMapping("/discovery-runs/{runId}")
	public DiscoveryRunResponse getDiscoveryRun(@PathVariable UUID runId) {
		return discoveryService.getRun(runId);
	}

	@GetMapping("/discovery-runs/{runId}/operations")
	public Page<DiscoveredOperationResponse> listOperations(
			@PathVariable UUID runId,
			@RequestParam(required = false) String operationType,
			@RequestParam(required = false) MappingStatus mappingStatus,
			@RequestParam(required = false) String instrumentUid,
			@RequestParam(required = false) String currency,
			@RequestParam(required = false) Instant from,
			@RequestParam(required = false) Instant to,
			@RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "50") int size,
			@RequestParam(defaultValue = "false") boolean includeRawPayload
	) {
		return discoveryService.listOperations(
				runId, operationType, mappingStatus, instrumentUid, currency, from, to, page, size, includeRawPayload
		);
	}

	@GetMapping("/discovery-runs/{runId}/operations/{operationId}")
	public DiscoveredOperationResponse getOperation(
			@PathVariable UUID runId,
			@PathVariable UUID operationId,
			@RequestParam(defaultValue = "false") boolean includeRawPayload
	) {
		return discoveryService.getOperation(runId, operationId, includeRawPayload);
	}

	@GetMapping("/discovery-runs/{runId}/instruments")
	public Page<DiscoveredInstrumentResponse> listInstruments(
			@PathVariable UUID runId,
			@RequestParam(required = false) InstrumentFetchStatus fetchStatus,
			@RequestParam(required = false) Boolean linked,
			@RequestParam(required = false) String ticker,
			@RequestParam(required = false) String instrumentUid,
			@RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "50") int size
	) {
		return discoveryService.listInstruments(runId, fetchStatus, linked, ticker, instrumentUid, page, size);
	}

	@GetMapping("/discovery-runs/{runId}/operation-types")
	public List<OperationTypeSummaryResponse> operationTypes(@PathVariable UUID runId) {
		return discoveryService.operationTypeSummary(runId);
	}

	@GetMapping("/discovery-runs/{runId}/unresolved-instruments")
	public List<UnresolvedInstrumentResponse> unresolvedInstruments(@PathVariable UUID runId) {
		return discoveryService.unresolvedInstruments(runId);
	}

	@GetMapping("/discovery-runs/{runId}/export")
	public ResponseEntity<List<Map<String, Object>>> export(
			@PathVariable UUID runId,
			@RequestParam(defaultValue = "false") boolean includeRawPayload
	) {
		return ResponseEntity.ok(discoveryService.export(runId, includeRawPayload));
	}
}
