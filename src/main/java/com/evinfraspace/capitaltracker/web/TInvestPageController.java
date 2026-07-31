package com.evinfraspace.CapitalTracker.web;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import com.evinfraspace.CapitalTracker.account.BrokerAccountService;
import com.evinfraspace.CapitalTracker.common.error.DomainException;
import com.evinfraspace.CapitalTracker.instrument.InstrumentService;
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
import com.evinfraspace.CapitalTracker.tinvest.dto.LinkExternalAccountRequest;
import com.evinfraspace.CapitalTracker.tinvest.dto.LinkInstrumentRequest;
import com.evinfraspace.CapitalTracker.tinvest.dto.SyncMarketPricesRequest;
import com.evinfraspace.CapitalTracker.tinvest.dto.SyncMarketPricesResponse;

@Controller
@RequestMapping("/t-invest")
public class TInvestPageController {

	private final TInvestStatusService statusService;
	private final TInvestAccountService accountService;
	private final TInvestDiscoveryService discoveryService;
	private final TInvestImportService importService;
	private final TInvestInstrumentLinkService instrumentLinkService;
	private final TInvestMarketPriceSyncService marketPriceSyncService;
	private final BrokerAccountService brokerAccountService;
	private final InstrumentService instrumentService;
	private final ZoneId appTimeZone;

	public TInvestPageController(
			TInvestStatusService statusService,
			TInvestAccountService accountService,
			TInvestDiscoveryService discoveryService,
			TInvestImportService importService,
			TInvestInstrumentLinkService instrumentLinkService,
			TInvestMarketPriceSyncService marketPriceSyncService,
			BrokerAccountService brokerAccountService,
			InstrumentService instrumentService,
			ZoneId appTimeZone
	) {
		this.statusService = statusService;
		this.accountService = accountService;
		this.discoveryService = discoveryService;
		this.importService = importService;
		this.instrumentLinkService = instrumentLinkService;
		this.marketPriceSyncService = marketPriceSyncService;
		this.brokerAccountService = brokerAccountService;
		this.instrumentService = instrumentService;
		this.appTimeZone = appTimeZone;
	}

	@GetMapping
	public String page(
			@RequestParam(required = false) UUID runId,
			@RequestParam(required = false) String operationType,
			@RequestParam(required = false) MappingStatus mappingStatus,
			@RequestParam(required = false) String instrumentUid,
			@RequestParam(required = false) String currency,
			@RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "50") int size,
			@RequestParam(defaultValue = "false") boolean showRaw,
			Model model
	) {
		prepareCommon(model);
		if (runId != null) {
			try {
				DiscoveryRunResponse run = discoveryService.getRun(runId);
				model.addAttribute("run", run);
				model.addAttribute("typeSummary", discoveryService.operationTypeSummary(runId));
				model.addAttribute("unresolvedInstruments", discoveryService.unresolvedInstruments(runId));
				Page<DiscoveredInstrumentResponse> discoveredInstruments = discoveryService.listInstruments(
						runId, null, null, null, null, 0, 200
				);
				model.addAttribute("discoveredInstruments", discoveredInstruments);
				Page<DiscoveredOperationResponse> ops = discoveryService.listOperations(
						runId, operationType, mappingStatus, instrumentUid, currency, null, null, page, size, showRaw
				);
				model.addAttribute("operations", ops);
				model.addAttribute("operationType", operationType);
				model.addAttribute("mappingStatus", mappingStatus);
				model.addAttribute("instrumentUid", instrumentUid);
				model.addAttribute("currency", currency);
				model.addAttribute("showRaw", showRaw);
				model.addAttribute("fetchStatuses", InstrumentFetchStatus.values());
			}
			catch (DomainException ex) {
				model.addAttribute("errorMessage", ex.getMessage());
				model.addAttribute("errorCode", ex.getCode());
			}
		}
		return "t-invest";
	}

	@PostMapping("/check")
	public String check(RedirectAttributes redirectAttributes) {
		try {
			var accounts = accountService.listAccounts();
			redirectAttributes.addFlashAttribute(
					"successMessage",
					"Подключение успешно. Счетов: " + accounts.size()
			);
		}
		catch (DomainException ex) {
			redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
			redirectAttributes.addFlashAttribute("errorCode", ex.getCode());
		}
		return "redirect:/t-invest";
	}

	@PostMapping("/account-links")
	public String linkAccount(
			@RequestParam String externalAccountId,
			@RequestParam UUID internalAccountId,
			RedirectAttributes redirectAttributes
	) {
		try {
			accountService.linkAccount(new LinkExternalAccountRequest(externalAccountId, internalAccountId));
			redirectAttributes.addFlashAttribute("successMessage", "Счёт связан");
		}
		catch (DomainException ex) {
			redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
			redirectAttributes.addFlashAttribute("errorCode", ex.getCode());
		}
		return "redirect:/t-invest";
	}

	@PostMapping("/instrument-links")
	public String linkInstrument(
			@RequestParam String instrumentUid,
			@RequestParam UUID instrumentId,
			@RequestParam(required = false) String figi,
			@RequestParam(required = false) String positionUid,
			@RequestParam(required = false) String ticker,
			@RequestParam(required = false) String classCode,
			@RequestParam(required = false) UUID runId,
			RedirectAttributes redirectAttributes
	) {
		try {
			var result = instrumentLinkService.linkAndReclassify(new LinkInstrumentRequest(
					instrumentUid, instrumentId, figi, positionUid, ticker, classCode, runId
			));
			var reclassify = result.reclassify();
			String runHint = "";
			if (runId != null && reclassify.requestedRun() != null) {
				runHint = "; run mapped=" + reclassify.requestedRun().mappedOperations()
						+ ", unresolved=" + reclassify.requestedRun().unresolvedInstruments();
			}
			else if (!reclassify.updatedRuns().isEmpty()) {
				runHint = "; updated runs=" + reclassify.updatedRuns().size();
			}
			redirectAttributes.addFlashAttribute(
					"successMessage",
					"Инструмент связан. Переклассифицировано операций: "
							+ reclassify.reclassifiedOperations()
							+ ", snapshots: " + reclassify.updatedSnapshots()
							+ runHint
			);
		}
		catch (DomainException ex) {
			redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
			redirectAttributes.addFlashAttribute("errorCode", ex.getCode());
		}
		if (runId != null) {
			redirectAttributes.addAttribute("runId", runId);
		}
		return "redirect:/t-invest";
	}

	@PostMapping("/discovery-runs")
	public String startDiscovery(
			@RequestParam String externalAccountId,
			@RequestParam(required = false) UUID internalAccountId,
			@RequestParam LocalDate fromDate,
			@RequestParam LocalDate toDate,
			RedirectAttributes redirectAttributes
	) {
		try {
			// Half-open [fromInclusive, toExclusive) in configured ZoneId (DST-safe).
			Instant fromInclusive = fromDate.atStartOfDay(appTimeZone).toInstant();
			Instant toExclusive = toDate.plusDays(1).atStartOfDay(appTimeZone).toInstant();
			DiscoveryRunResponse run = discoveryService.runDiscovery(new CreateDiscoveryRunRequest(
					externalAccountId, internalAccountId, fromInclusive, toExclusive
			));
			redirectAttributes.addAttribute("runId", run.id());
			redirectAttributes.addFlashAttribute(
					"successMessage",
					"Discovery завершён: операций " + run.operationsLoaded()
			);
		}
		catch (DomainException ex) {
			redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
			redirectAttributes.addFlashAttribute("errorCode", ex.getCode());
		}
		return "redirect:/t-invest";
	}

	@PostMapping("/market-prices/sync")
	public String syncMarketPrices(
			@RequestParam LocalDate fromDate,
			@RequestParam LocalDate toDate,
			RedirectAttributes redirectAttributes
	) {
		try {
			SyncMarketPricesResponse result = marketPriceSyncService.sync(
					new SyncMarketPricesRequest(fromDate, toDate, null)
			);
			redirectAttributes.addFlashAttribute(
					"successMessage",
					"Цены загружены: инструментов " + result.instrumentsSynced()
							+ "/" + result.instrumentsRequested()
							+ ", вставлено " + result.pricesInserted()
							+ ", пропущено " + result.pricesSkipped()
							+ (result.instrumentsFailed() > 0
							? ", ошибок " + result.instrumentsFailed()
							: "")
			);
			if (result.instrumentsFailed() > 0 && !result.failures().isEmpty()) {
				var first = result.failures().getFirst();
				redirectAttributes.addFlashAttribute(
						"errorMessage",
						"Часть инструментов не загрузилась, например "
								+ first.instrumentUid() + ": " + first.message()
				);
				redirectAttributes.addFlashAttribute("errorCode", first.code());
			}
		}
		catch (DomainException ex) {
			redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
			redirectAttributes.addFlashAttribute("errorCode", ex.getCode());
		}
		return "redirect:/t-invest";
	}

	@PostMapping("/discovery-runs/import-preview")
	public String previewImport(
			@RequestParam UUID runId,
			RedirectAttributes redirectAttributes
	) {
		try {
			var result = importService.previewDiscoveryRun(runId);
			if (result.preview() == null) {
				var statistics = result.mapping().statistics();
				redirectAttributes.addFlashAttribute(
						"errorMessage",
						"Нет операций для preview: mapped=" + statistics.mapped()
								+ ", review=" + statistics.requiresReview()
								+ ", ignored=" + statistics.ignored()
								+ ", errors=" + statistics.mappingErrors()
				);
				redirectAttributes.addAttribute("runId", runId);
				return "redirect:/t-invest";
			}
			redirectAttributes.addAttribute("batchId", result.preview().id());
			redirectAttributes.addAttribute("accountId", result.preview().accountId());
			redirectAttributes.addFlashAttribute(
					"successMessage",
					"T-Invest preview создан: mapped=" + result.mapping().statistics().mapped()
							+ ", review=" + result.mapping().statistics().requiresReview()
							+ ", ignored=" + result.mapping().statistics().ignored()
			);
			return "redirect:/imports";
		}
		catch (DomainException ex) {
			redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
			redirectAttributes.addFlashAttribute("errorCode", ex.getCode());
			redirectAttributes.addAttribute("runId", runId);
			return "redirect:/t-invest";
		}
	}

	private void prepareCommon(Model model) {
		model.addAttribute("status", statusService.status());
		model.addAttribute("brokerAccounts", brokerAccountService.findAll());
		model.addAttribute("instruments", instrumentService.findAll());
		model.addAttribute("mappingStatuses", MappingStatus.values());
		model.addAttribute("today", LocalDate.now(appTimeZone));
		model.addAttribute("defaultFrom", LocalDate.now(appTimeZone).minusMonths(1));
		try {
			model.addAttribute("accounts", accountService.listAccounts());
		}
		catch (DomainException ex) {
			model.addAttribute("accounts", List.of());
			if (!model.containsAttribute("errorMessage")) {
				model.addAttribute("accountsError", ex.getMessage());
				model.addAttribute("accountsErrorCode", ex.getCode());
			}
		}
	}
}
