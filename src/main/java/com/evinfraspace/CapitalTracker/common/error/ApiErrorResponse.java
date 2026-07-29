package com.evinfraspace.CapitalTracker.common.error;

import java.time.Instant;
import java.util.List;

import com.fasterxml.jackson.annotation.JsonInclude;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record ApiErrorResponse(
		String code,
		String message,
		Instant timestamp,
		String path,
		List<FieldErrorItem> fieldErrors,
		List<String> currencies
) {
	public ApiErrorResponse(
			String code,
			String message,
			Instant timestamp,
			String path,
			List<FieldErrorItem> fieldErrors
	) {
		this(code, message, timestamp, path, fieldErrors, null);
	}

	public record FieldErrorItem(String field, String message) {
	}
}
