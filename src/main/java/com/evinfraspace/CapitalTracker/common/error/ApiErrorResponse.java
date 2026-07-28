package com.evinfraspace.CapitalTracker.common.error;

import java.time.Instant;

public record ApiErrorResponse(
		String code,
		String message,
		Instant timestamp,
		String path,
		java.util.List<FieldErrorItem> fieldErrors
) {
	public record FieldErrorItem(String field, String message) {
	}
}
