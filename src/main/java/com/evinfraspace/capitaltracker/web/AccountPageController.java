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
import com.evinfraspace.CapitalTracker.account.BrokerType;
import com.evinfraspace.CapitalTracker.account.dto.CreateAccountRequest;
import com.evinfraspace.CapitalTracker.common.CurrencyCode;
import com.evinfraspace.CapitalTracker.common.error.DomainException;

import jakarta.validation.Valid;

@Controller
@RequestMapping("/accounts")
public class AccountPageController {

	private final BrokerAccountService accountService;

	public AccountPageController(BrokerAccountService accountService) {
		this.accountService = accountService;
	}

	@GetMapping
	public String page(Model model) {
		prepare(model);
		if (!model.containsAttribute("form")) {
			model.addAttribute("form", new CreateAccountRequest("", BrokerType.OTHER, CurrencyCode.RUB));
		}
		return "accounts";
	}

	@PostMapping
	public String create(
			@Valid @ModelAttribute("form") CreateAccountRequest form,
			BindingResult bindingResult,
			Model model,
			RedirectAttributes redirectAttributes
	) {
		if (bindingResult.hasErrors()) {
			prepare(model);
			return "accounts";
		}
		try {
			accountService.create(form);
			redirectAttributes.addFlashAttribute("successMessage", "Счёт успешно создан");
			return "redirect:/accounts";
		}
		catch (DomainException ex) {
			model.addAttribute("errorMessage", ex.getMessage());
			prepare(model);
			return "accounts";
		}
	}

	private void prepare(Model model) {
		model.addAttribute("accounts", accountService.findAll());
		model.addAttribute("brokers", BrokerType.values());
		model.addAttribute("currencies", CurrencyCode.values());
	}
}
