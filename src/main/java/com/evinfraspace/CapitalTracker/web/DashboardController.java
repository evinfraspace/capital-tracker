package com.evinfraspace.CapitalTracker.web;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

import com.evinfraspace.CapitalTracker.account.AccountOpeningSnapshotService;
import com.evinfraspace.CapitalTracker.account.BrokerAccountService;
import com.evinfraspace.CapitalTracker.account.dto.AccountResponse;
import com.evinfraspace.CapitalTracker.common.error.DomainException;
import com.evinfraspace.CapitalTracker.operation.PortfolioOperationService;
import com.evinfraspace.CapitalTracker.operation.dto.OperationResponse;
import com.evinfraspace.CapitalTracker.portfolio.HistoryInterval;
import com.evinfraspace.CapitalTracker.portfolio.PortfolioHistoryDateGenerator;
import com.evinfraspace.CapitalTracker.portfolio.PortfolioService;
import com.evinfraspace.CapitalTracker.portfolio.dto.PortfolioPeriodEvaluation;
import com.evinfraspace.CapitalTracker.portfolio.dto.PortfolioValueResponse;

import tools.jackson.databind.ObjectMapper;

@Controller
public class DashboardController {

	private static final int RECENT_OPERATIONS_LIMIT = 10;
	private static final int AUTO_DAY_MAX_SPAN = 90;

	private final BrokerAccountService accountService;
	private final AccountOpeningSnapshotService openingSnapshotService;
	private final PortfolioService portfolioService;
	private final PortfolioOperationService operationService;
	private final PortfolioUiMapper uiMapper;
	private final AppDateTimeSupport dateTimeSupport;
	private final ObjectMapper objectMapper;

	public DashboardController(
			BrokerAccountService accountService,
			AccountOpeningSnapshotService openingSnapshotService,
			PortfolioService portfolioService,
			PortfolioOperationService operationService,
			PortfolioUiMapper uiMapper,
			AppDateTimeSupport dateTimeSupport,
			ObjectMapper objectMapper
	) {
		this.accountService = accountService;
		this.openingSnapshotService = openingSnapshotService;
		this.portfolioService = portfolioService;
		this.operationService = operationService;
		this.uiMapper = uiMapper;
		this.dateTimeSupport = dateTimeSupport;
		this.objectMapper = objectMapper;
	}

	@GetMapping("/")
	public String dashboard(
			@RequestParam(required = false) UUID accountId,
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
			Model model
	) {
		List<AccountResponse> accounts = accountService.findAll();
		model.addAttribute("accounts", accounts);
		model.addAttribute("accountId", accountId);
		model.addAttribute("from", from);
		model.addAttribute("to", to);
		model.addAttribute("timeZoneId", dateTimeSupport.zoneDisplayName());
		model.addAttribute("trackingStart", null);
		model.addAttribute("openingSnapshotLink", null);

		if (accountId != null) {
			openingSnapshotService.findByAccountId(accountId).ifPresent(snapshot -> {
				model.addAttribute("trackingStart", snapshot.effectiveAt());
				model.addAttribute("openingSnapshotLink", "/accounts/" + accountId + "/opening-snapshot");
			});
		}

		if (accountId == null || from == null || to == null) {
			model.addAttribute("calculated", false);
			model.addAttribute("history", null);
			model.addAttribute("chartJson", "null");
			return "dashboard";
		}

		model.addAttribute("calculated", true);
		try {
			HistoryInterval interval = chooseInterval(from, to);
			PortfolioPeriodEvaluation evaluation = portfolioService.evaluatePeriod(accountId, from, to, interval);
			List<OperationResponse> recentOperations = operationService.search(accountId, null, null, null)
					.stream()
					.limit(RECENT_OPERATIONS_LIMIT)
					.toList();

			model.addAttribute("change", evaluation.change());
			model.addAttribute("endValue", evaluation.endValue());
			model.addAttribute("positions", uiMapper.toPositionViews(evaluation.endValue()));
			model.addAttribute("history", evaluation.history());
			model.addAttribute("chartJson", objectMapper.writeValueAsString(evaluation.history()));
			model.addAttribute("recentOperations", uiMapper.toOperationViews(recentOperations));
			model.addAttribute("currency", evaluation.change().currency());
			model.addAttribute("historyInterval", interval);
			model.addAttribute("fxRequired", false);
			model.addAttribute("valuationStatus", evaluation.endValue().valuationStatus());
			model.addAttribute("currencyBuckets", evaluation.endValue().currencyBuckets());
		}
		catch (DomainException ex) {
			if ("FX_CONVERSION_REQUIRED".equals(ex.getCode())) {
				PortfolioValueResponse endValue = portfolioService.value(accountId, to);
				List<OperationResponse> recentOperations = operationService.search(accountId, null, null, null)
						.stream()
						.limit(RECENT_OPERATIONS_LIMIT)
						.toList();
				model.addAttribute("fxRequired", true);
				model.addAttribute("fxWarning", "Для общей оценки и графика нужны валютные курсы");
				model.addAttribute("endValue", endValue);
				model.addAttribute("positions", uiMapper.toPositionViews(endValue));
				model.addAttribute("currencyBuckets", endValue.currencyBuckets());
				model.addAttribute("valuationStatus", endValue.valuationStatus());
				model.addAttribute("currency", endValue.reportingCurrency());
				model.addAttribute("recentOperations", uiMapper.toOperationViews(recentOperations));
				model.addAttribute("change", null);
				model.addAttribute("history", null);
				model.addAttribute("chartJson", "null");
				model.addAttribute("errorCode", ex.getCode());
			}
			else {
				model.addAttribute("errorMessage", ex.getMessage());
				model.addAttribute("errorCode", ex.getCode());
				model.addAttribute("history", null);
				model.addAttribute("chartJson", "null");
				model.addAttribute("fxRequired", false);
			}
		}
		return "dashboard";
	}

	static HistoryInterval chooseInterval(LocalDate from, LocalDate to) {
		long days = ChronoUnit.DAYS.between(from, to) + 1;
		if (days <= AUTO_DAY_MAX_SPAN && days <= PortfolioHistoryDateGenerator.MAX_DAY_SPAN_DAYS) {
			return HistoryInterval.DAY;
		}
		return HistoryInterval.MONTH;
	}
}
