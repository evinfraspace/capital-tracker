package com.evinfraspace.CapitalTracker.common.error;

import java.time.Instant;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

import jakarta.servlet.http.HttpServletRequest;

@RestControllerAdvice(annotations = RestController.class)
public class ApiExceptionHandler {

	private static final Logger log = LoggerFactory.getLogger(ApiExceptionHandler.class);

	@ExceptionHandler(FxConversionRequiredException.class)
	public ResponseEntity<ApiErrorResponse> handleFxConversion(
			FxConversionRequiredException ex,
			HttpServletRequest request
	) {
		List<String> currencies = ex.getCurrencies().stream().map(Enum::name).toList();
		return ResponseEntity.status(ex.getHttpStatus()).body(new ApiErrorResponse(
				ex.getCode(),
				ex.getMessage(),
				Instant.now(),
				request.getRequestURI(),
				List.of(),
				currencies
		));
	}

	@ExceptionHandler(DomainException.class)
	public ResponseEntity<ApiErrorResponse> handleDomain(DomainException ex, HttpServletRequest request) {
		return ResponseEntity.status(ex.getHttpStatus()).body(error(
				ex.getCode(),
				ex.getMessage(),
				request.getRequestURI(),
				List.of()
		));
	}

	@ExceptionHandler(MethodArgumentNotValidException.class)
	public ResponseEntity<ApiErrorResponse> handleValidation(
			MethodArgumentNotValidException ex,
			HttpServletRequest request
	) {
		List<ApiErrorResponse.FieldErrorItem> fields = ex.getBindingResult().getFieldErrors().stream()
				.map(this::toFieldError)
				.toList();
		return ResponseEntity.badRequest().body(error(
				"VALIDATION_ERROR",
				"Request validation failed",
				request.getRequestURI(),
				fields
		));
	}

	@ExceptionHandler({
			MissingServletRequestParameterException.class,
			MethodArgumentTypeMismatchException.class,
			HttpMessageNotReadableException.class,
			IllegalArgumentException.class
	})
	public ResponseEntity<ApiErrorResponse> handleBadRequest(Exception ex, HttpServletRequest request) {
		return ResponseEntity.badRequest().body(error(
				"BAD_REQUEST",
				ex.getMessage() != null ? ex.getMessage() : "Bad request",
				request.getRequestURI(),
				List.of()
		));
	}

	@ExceptionHandler(DataIntegrityViolationException.class)
	public ResponseEntity<ApiErrorResponse> handleConflict(
			DataIntegrityViolationException ex,
			HttpServletRequest request
	) {
		return ResponseEntity.status(HttpStatus.CONFLICT).body(error(
				"DATA_CONFLICT",
				"Data constraint violated",
				request.getRequestURI(),
				List.of()
		));
	}

	@ExceptionHandler(Exception.class)
	public ResponseEntity<ApiErrorResponse> handleGeneric(Exception ex, HttpServletRequest request) {
		log.error("Unexpected server error on {}", request.getRequestURI(), ex);
		return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(error(
				"INTERNAL_ERROR",
				"Unexpected server error",
				request.getRequestURI(),
				List.of()
		));
	}

	private ApiErrorResponse.FieldErrorItem toFieldError(FieldError fieldError) {
		return new ApiErrorResponse.FieldErrorItem(fieldError.getField(), fieldError.getDefaultMessage());
	}

	private ApiErrorResponse error(
			String code,
			String message,
			String path,
			List<ApiErrorResponse.FieldErrorItem> fieldErrors
	) {
		return new ApiErrorResponse(code, message, Instant.now(), path, fieldErrors);
	}
}
