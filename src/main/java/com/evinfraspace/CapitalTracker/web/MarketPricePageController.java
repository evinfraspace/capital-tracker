package com.evinfraspace.CapitalTracker.web;

import java.time.LocalDate;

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
import com.evinfraspace.CapitalTracker.marketprice.MarketPriceService;
import com.evinfraspace.CapitalTracker.marketprice.dto.CreateMarketPriceRequest;

import jakarta.validation.Valid;

@Controller
@RequestMapping("/market-prices")
public class MarketPricePageController {

	private final MarketPriceService marketPriceService;
	private final InstrumentService instrumentService;

	public MarketPricePageController(
			MarketPriceService marketPriceService,
			InstrumentService instrumentService
	) {
		this.marketPriceService = marketPriceService;
		this.instrumentService = instrumentService;
	}

	@GetMapping
	public String page(Model model) {
		prepare(model);
		if (!model.containsAttribute("form")) {
			model.addAttribute("form", new CreateMarketPriceRequest(
					null,
					LocalDate.now(),
					null,
					CurrencyCode.RUB,
					"MANUAL"
			));
		}
		return "market-prices";
	}

	@PostMapping
	public String create(
			@Valid @ModelAttribute("form") CreateMarketPriceRequest form,
			BindingResult bindingResult,
			Model model,
			RedirectAttributes redirectAttributes
	) {
		if (bindingResult.hasErrors()) {
			prepare(model);
			return "market-prices";
		}
		try {
			marketPriceService.create(form);
			redirectAttributes.addFlashAttribute("successMessage", "Рыночная цена успешно сохранена");
			return "redirect:/market-prices";
		}
		catch (DomainException ex) {
			model.addAttribute("errorMessage", ex.getMessage());
			prepare(model);
			return "market-prices";
		}
	}

	private void prepare(Model model) {
		model.addAttribute("prices", marketPriceService.search(null, null, null));
		model.addAttribute("instruments", instrumentService.findAll());
		model.addAttribute("currencies", CurrencyCode.values());
	}
}
