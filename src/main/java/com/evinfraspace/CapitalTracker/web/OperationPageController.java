package com.evinfraspace.CapitalTracker.web;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import com.evinfraspace.CapitalTracker.account.BrokerAccountService;
import com.evinfraspace.CapitalTracker.common.CurrencyCode;
import com.evinfraspace.CapitalTracker.common.error.DomainException;
import com.evinfraspace.CapitalTracker.instrument.InstrumentService;
import com.evinfraspace.CapitalTracker.operation.OperationSource;
import com.evinfraspace.CapitalTracker.operation.OperationType;
import com.evinfraspace.CapitalTracker.operation.PortfolioOperationService;

import jakarta.validation.Valid;

@Controller
@RequestMapping("/operations")
public class OperationPageController {

	private final PortfolioOperationService operationService;
	private final BrokerAccountService accountService;
	private final InstrumentService instrumentService;
	private final PortfolioUiMapper uiMapper;
	private final AppDateTimeSupport dateTimeSupport;

	public OperationPageController(
			PortfolioOperationService operationService,
			BrokerAccountService accountService,
			InstrumentService instrumentService,
			PortfolioUiMapper uiMapper,
			AppDateTimeSupport dateTimeSupport
	) {
		this.operationService = operationService;
		this.accountService = accountService;
		this.instrumentService = instrumentService;
		this.uiMapper = uiMapper;
		this.dateTimeSupport = dateTimeSupport;
	}

	@GetMapping
	public String page(Model model) {
		prepare(model);
		if (!model.containsAttribute("form")) {
			OperationForm form = new OperationForm();
			form.setType(OperationType.DEPOSIT);
			form.setCurrency(CurrencyCode.RUB);
			form.setSource(OperationSource.MANUAL);
			form.setOccurredAt(dateTimeSupport.nowLocal());
			model.addAttribute("form", form);
		}
		return "operations";
	}

	@PostMapping
	public String create(
			@Valid @ModelAttribute("form") OperationForm form,
			BindingResult bindingResult,
			Model model,
			RedirectAttributes redirectAttributes
	) {
		if (bindingResult.hasErrors()) {
			prepare(model);
			return "operations";
		}
		try {
			operationService.create(form.toRequest(dateTimeSupport));
			redirectAttributes.addFlashAttribute("successMessage", "Операция успешно создана");
			return "redirect:/operations";
		}
		catch (DomainException ex) {
			model.addAttribute("errorMessage", ex.getMessage());
			model.addAttribute("errorCode", ex.getCode());
			prepare(model);
			return "operations";
		}
	}

	private void prepare(Model model) {
		model.addAttribute("operations", uiMapper.toOperationViews(operationService.search(null, null, null, null)));
		model.addAttribute("accounts", accountService.findAll());
		model.addAttribute("instruments", instrumentService.findAll());
		model.addAttribute("types", OperationType.values());
		model.addAttribute("currencies", CurrencyCode.values());
		model.addAttribute("sources", OperationSource.values());
		model.addAttribute("timeZoneId", dateTimeSupport.zoneDisplayName());
	}
}
