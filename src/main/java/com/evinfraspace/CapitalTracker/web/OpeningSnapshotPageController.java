package com.evinfraspace.CapitalTracker.web;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import com.evinfraspace.CapitalTracker.account.AccountOpeningSnapshotService;
import com.evinfraspace.CapitalTracker.account.BrokerAccountService;
import com.evinfraspace.CapitalTracker.account.OpeningSnapshotSource;
import com.evinfraspace.CapitalTracker.account.dto.OpeningSnapshotResponse;
import com.evinfraspace.CapitalTracker.account.dto.UpsertOpeningSnapshotRequest;
import com.evinfraspace.CapitalTracker.common.CurrencyCode;
import com.evinfraspace.CapitalTracker.common.MoneyMath;
import com.evinfraspace.CapitalTracker.common.error.DomainException;
import com.evinfraspace.CapitalTracker.common.error.DomainExceptions;
import com.evinfraspace.CapitalTracker.instrument.InstrumentService;
import com.evinfraspace.CapitalTracker.instrument.dto.InstrumentResponse;
import com.evinfraspace.CapitalTracker.web.dto.OpeningSnapshotForm;

@Controller
@RequestMapping("/accounts/{accountId}/opening-snapshot")
public class OpeningSnapshotPageController {

	private final BrokerAccountService accountService;
	private final AccountOpeningSnapshotService snapshotService;
	private final InstrumentService instrumentService;
	private final AppDateTimeSupport dateTimeSupport;

	public OpeningSnapshotPageController(
			BrokerAccountService accountService,
			AccountOpeningSnapshotService snapshotService,
			InstrumentService instrumentService,
			AppDateTimeSupport dateTimeSupport
	) {
		this.accountService = accountService;
		this.snapshotService = snapshotService;
		this.instrumentService = instrumentService;
		this.dateTimeSupport = dateTimeSupport;
	}

	@GetMapping
	public String page(@PathVariable UUID accountId, Model model) {
		prepare(accountId, model, null);
		return "opening-snapshot";
	}

	@PostMapping
	public String save(
			@PathVariable UUID accountId,
			@ModelAttribute("form") OpeningSnapshotForm form,
			Model model,
			RedirectAttributes redirectAttributes
	) {
		try {
			UpsertOpeningSnapshotRequest request = toRequest(form);
			snapshotService.createOrReplace(accountId, request);
			redirectAttributes.addFlashAttribute("successMessage", "Начальный снимок сохранён");
			return "redirect:/accounts/" + accountId + "/opening-snapshot";
		}
		catch (DomainException | IllegalArgumentException ex) {
			model.addAttribute("errorMessage", ex.getMessage());
			if (ex instanceof DomainException domainException) {
				model.addAttribute("errorCode", domainException.getCode());
			}
			prepare(accountId, model, form);
			return "opening-snapshot";
		}
	}

	@PostMapping("/delete")
	public String delete(
			@PathVariable UUID accountId,
			RedirectAttributes redirectAttributes,
			Model model
	) {
		try {
			snapshotService.delete(accountId);
			redirectAttributes.addFlashAttribute("successMessage", "Начальный снимок удалён");
			return "redirect:/accounts/" + accountId + "/opening-snapshot";
		}
		catch (DomainException ex) {
			model.addAttribute("errorMessage", ex.getMessage());
			model.addAttribute("errorCode", ex.getCode());
			prepare(accountId, model, null);
			return "opening-snapshot";
		}
	}

	private UpsertOpeningSnapshotRequest toRequest(OpeningSnapshotForm form) {
		if (form == null || isBlank(form.getEffectiveAtLocal())) {
			throw DomainExceptions.openingSnapshotInvalid("effectiveAt is required");
		}

		LocalDateTime effectiveAtLocal;
		try {
			effectiveAtLocal = LocalDateTime.parse(form.getEffectiveAtLocal());
		}
		catch (DateTimeParseException ex) {
			throw DomainExceptions.openingSnapshotInvalid("effectiveAt is invalid: " + form.getEffectiveAtLocal());
		}

		List<UpsertOpeningSnapshotRequest.CashBalanceRequest> cash = new ArrayList<>();
		List<OpeningSnapshotForm.CashRow> cashRows =
				form.getCashBalances() == null ? List.of() : form.getCashBalances();
		for (OpeningSnapshotForm.CashRow row : cashRows) {
			if (row == null || row.isCompletelyEmpty()) {
				continue;
			}
			if (row.isPartiallyFilled()) {
				throw DomainExceptions.openingSnapshotCashInvalid(
						"Cash row must include both currency and amount, or be left empty"
				);
			}
			CurrencyCode currency;
			try {
				currency = CurrencyCode.valueOf(row.getCurrency().trim());
			}
			catch (IllegalArgumentException ex) {
				throw DomainExceptions.openingSnapshotCashInvalid(
						"Unsupported cash currency: " + row.getCurrency()
				);
			}
			BigDecimal amount;
			try {
				amount = new BigDecimal(row.getAmount().trim());
			}
			catch (NumberFormatException ex) {
				throw DomainExceptions.openingSnapshotCashInvalid(
						"Cash amount is not a number for currency " + currency + ": " + row.getAmount()
				);
			}
			cash.add(new UpsertOpeningSnapshotRequest.CashBalanceRequest(currency, amount));
		}

		List<UpsertOpeningSnapshotRequest.PositionRequest> positions = new ArrayList<>();
		List<OpeningSnapshotForm.PositionRow> positionRows =
				form.getPositions() == null ? List.of() : form.getPositions();
		for (OpeningSnapshotForm.PositionRow row : positionRows) {
			if (row == null || row.isCompletelyEmpty()) {
				continue;
			}
			if (row.isPartiallyFilled()) {
				throw DomainExceptions.openingSnapshotPositionInvalid(
						"Position row must include instrument, quantity and valuation unit price, or be left empty"
				);
			}
			UUID instrumentId;
			try {
				instrumentId = UUID.fromString(row.getInstrumentId().trim());
			}
			catch (IllegalArgumentException ex) {
				throw DomainExceptions.openingSnapshotPositionInvalid(
						"instrumentId is invalid: " + row.getInstrumentId()
				);
			}
			BigDecimal quantity;
			BigDecimal valuationUnitPrice;
			try {
				quantity = new BigDecimal(row.getQuantity().trim());
				valuationUnitPrice = new BigDecimal(row.getValuationUnitPrice().trim());
			}
			catch (NumberFormatException ex) {
				throw DomainExceptions.openingSnapshotPositionInvalid(
						"Position quantity/price must be numbers for instrument " + instrumentId
				);
			}
			positions.add(new UpsertOpeningSnapshotRequest.PositionRequest(
					instrumentId,
					quantity,
					valuationUnitPrice
			));
		}

		return new UpsertOpeningSnapshotRequest(
				dateTimeSupport.toInstant(effectiveAtLocal),
				OpeningSnapshotSource.MANUAL,
				form.getNote(),
				cash,
				positions
		);
	}

	private void prepare(UUID accountId, Model model, OpeningSnapshotForm submittedForm) {
		var account = accountService.getById(accountId);
		OpeningSnapshotResponse snapshot = snapshotService.findByAccountId(accountId).orElse(null);
		List<InstrumentResponse> instruments = instrumentService.findAll();
		List<PositionView> positionViews = List.of();
		if (snapshot != null) {
			positionViews = snapshot.positions().stream()
					.map(p -> {
						InstrumentResponse instrument = instruments.stream()
								.filter(i -> i.id().equals(p.instrumentId()))
								.findFirst()
								.orElse(null);
						BigDecimal mv = MoneyMath.multiplyMoney(p.quantity(), p.valuationUnitPrice());
						return new PositionView(
								p.instrumentId(),
								instrument == null ? p.instrumentId().toString() : instrument.ticker(),
								instrument == null ? null : instrument.currency(),
								p.quantity(),
								p.valuationUnitPrice(),
								mv
						);
					})
					.toList();
		}

		OpeningSnapshotForm form = submittedForm != null
				? submittedForm
				: formFromSnapshot(snapshot);

		model.addAttribute("account", account);
		model.addAttribute("accountId", accountId);
		model.addAttribute("snapshot", snapshot);
		model.addAttribute("positionViews", positionViews);
		model.addAttribute("instruments", instruments);
		model.addAttribute("currencies", CurrencyCode.values());
		model.addAttribute("timeZoneId", dateTimeSupport.zoneDisplayName());
		model.addAttribute("form", form);
	}

	private OpeningSnapshotForm formFromSnapshot(OpeningSnapshotResponse snapshot) {
		OpeningSnapshotForm form = new OpeningSnapshotForm();
		if (snapshot == null) {
			form.setEffectiveAtLocal(formatLocal(dateTimeSupport.nowLocal()));
			form.getCashBalances().add(new OpeningSnapshotForm.CashRow());
			form.getPositions().add(new OpeningSnapshotForm.PositionRow());
			return form;
		}
		form.setEffectiveAtLocal(formatLocal(dateTimeSupport.toLocalDateTime(snapshot.effectiveAt())));
		form.setNote(snapshot.note());
		for (OpeningSnapshotResponse.CashBalanceResponse cash : snapshot.cashBalances()) {
			form.getCashBalances().add(new OpeningSnapshotForm.CashRow(
					cash.currency().name(),
					cash.amount().toPlainString()
			));
		}
		for (OpeningSnapshotResponse.PositionResponse position : snapshot.positions()) {
			form.getPositions().add(new OpeningSnapshotForm.PositionRow(
					position.instrumentId().toString(),
					position.quantity().toPlainString(),
					position.valuationUnitPrice().toPlainString()
			));
		}
		if (form.getCashBalances().isEmpty()) {
			form.getCashBalances().add(new OpeningSnapshotForm.CashRow());
		}
		if (form.getPositions().isEmpty()) {
			form.getPositions().add(new OpeningSnapshotForm.PositionRow());
		}
		return form;
	}

	private static String formatLocal(LocalDateTime value) {
		return value == null ? null : value.toString();
	}

	private static boolean isBlank(String value) {
		return value == null || value.isBlank();
	}

	public record PositionView(
			UUID instrumentId,
			String ticker,
			CurrencyCode currency,
			BigDecimal quantity,
			BigDecimal valuationUnitPrice,
			BigDecimal marketValue
	) {
	}
}
