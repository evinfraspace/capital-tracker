package com.evinfraspace.CapitalTracker.web;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import com.evinfraspace.CapitalTracker.common.CurrencyCode;
import com.evinfraspace.CapitalTracker.common.error.DomainException;
import com.evinfraspace.CapitalTracker.instrument.InstrumentService;
import com.evinfraspace.CapitalTracker.instrument.InstrumentType;
import com.evinfraspace.CapitalTracker.instrument.dto.CreateInstrumentRequest;

import jakarta.validation.Valid;

@Controller
@RequestMapping("/instruments")
public class InstrumentPageController {

	private final InstrumentService instrumentService;

	public InstrumentPageController(InstrumentService instrumentService) {
		this.instrumentService = instrumentService;
	}

	@GetMapping
	public String page(Model model) {
		prepare(model);
		if (!model.containsAttribute("form")) {
			model.addAttribute("form", new CreateInstrumentRequest(null, "", "", InstrumentType.STOCK, CurrencyCode.RUB));
		}
		return "instruments";
	}

	@PostMapping
	public String create(
			@Valid @ModelAttribute("form") CreateInstrumentRequest form,
			BindingResult bindingResult,
			Model model,
			RedirectAttributes redirectAttributes
	) {
		if (bindingResult.hasErrors()) {
			prepare(model);
			return "instruments";
		}
		try {
			instrumentService.create(form);
			redirectAttributes.addFlashAttribute("successMessage", "Инструмент успешно создан");
			return "redirect:/instruments";
		}
		catch (DomainException ex) {
			model.addAttribute("errorMessage", ex.getMessage());
			prepare(model);
			return "instruments";
		}
	}

	private void prepare(Model model) {
		model.addAttribute("instruments", instrumentService.findAll());
		model.addAttribute("types", InstrumentType.values());
		model.addAttribute("currencies", CurrencyCode.values());
	}
}
