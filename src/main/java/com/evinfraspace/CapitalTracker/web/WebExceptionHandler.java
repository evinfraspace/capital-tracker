package com.evinfraspace.CapitalTracker.web;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.ResponseStatus;

import com.evinfraspace.CapitalTracker.common.error.DomainException;

import jakarta.servlet.http.HttpServletRequest;

/**
 * HTML error pages for MVC controllers. REST JSON errors stay in {@code ApiExceptionHandler}.
 */
@ControllerAdvice(basePackages = "com.evinfraspace.CapitalTracker.web")
public class WebExceptionHandler {

	private static final Logger log = LoggerFactory.getLogger(WebExceptionHandler.class);

	@ExceptionHandler(DomainException.class)
	public String handleDomain(DomainException ex, Model model, HttpServletRequest request) {
		model.addAttribute("status", ex.getHttpStatus());
		model.addAttribute("errorCode", ex.getCode());
		model.addAttribute("message", ex.getMessage());
		model.addAttribute("path", request.getRequestURI());
		if (ex.getHttpStatus() == HttpStatus.NOT_FOUND.value()) {
			return "error/404";
		}
		if (ex.getHttpStatus() == HttpStatus.CONFLICT.value()) {
			return "error/409";
		}
		if (ex.getHttpStatus() >= 500) {
			log.error("Domain error on HTML page {}", request.getRequestURI(), ex);
			return "error/500";
		}
		model.addAttribute("status", ex.getHttpStatus());
		return "error/generic";
	}

	@ExceptionHandler(Exception.class)
	@ResponseStatus(HttpStatus.INTERNAL_SERVER_ERROR)
	public String handleGeneric(Exception ex, Model model, HttpServletRequest request) {
		log.error("Unexpected server error on HTML page {}", request.getRequestURI(), ex);
		model.addAttribute("status", 500);
		model.addAttribute("errorCode", "INTERNAL_ERROR");
		model.addAttribute("message", "Произошла внутренняя ошибка сервера. Подробности записаны в журнал.");
		model.addAttribute("path", request.getRequestURI());
		return "error/500";
	}
}
