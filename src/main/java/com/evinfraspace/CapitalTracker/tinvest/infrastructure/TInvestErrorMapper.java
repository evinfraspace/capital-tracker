package com.evinfraspace.CapitalTracker.tinvest.infrastructure;

import java.util.concurrent.TimeoutException;

import org.springframework.http.HttpStatus;

import com.evinfraspace.CapitalTracker.common.error.DomainException;
import com.evinfraspace.CapitalTracker.tinvest.TInvestErrorCodes;

import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import ru.ttech.piapi.core.connector.exception.ServiceRuntimeException;

/**
 * Maps gRPC / SDK failures to domain errors. Never includes the token in messages.
 */
public final class TInvestErrorMapper {

	private TInvestErrorMapper() {
	}

	public static DomainException map(Throwable throwable) {
		Throwable root = unwrap(throwable);
		if (root instanceof DomainException domainException) {
			return domainException;
		}

		Status.Code code = null;
		String description = null;
		if (root instanceof ServiceRuntimeException sre) {
			code = sre.getErrorType();
			description = safeText(sre.getDescription());
		}
		else if (root instanceof StatusRuntimeException sre) {
			code = sre.getStatus().getCode();
			description = safeText(sre.getStatus().getDescription());
		}
		else if (root instanceof TimeoutException || isTimeoutMessage(root)) {
			return new DomainException(
					TInvestErrorCodes.T_INVEST_TIMEOUT,
					"T-Invest API request timed out",
					HttpStatus.GATEWAY_TIMEOUT.value()
			);
		}

		if (code == null) {
			return new DomainException(
					TInvestErrorCodes.T_INVEST_API_UNAVAILABLE,
					"Unexpected T-Invest API error",
					HttpStatus.BAD_GATEWAY.value()
			);
		}

		return switch (code) {
			case UNAUTHENTICATED -> new DomainException(
					TInvestErrorCodes.T_INVEST_AUTHENTICATION_FAILED,
					"T-Invest authentication failed (invalid or expired token)",
					HttpStatus.UNAUTHORIZED.value()
			);
			case PERMISSION_DENIED -> new DomainException(
					TInvestErrorCodes.T_INVEST_PERMISSION_DENIED,
					"T-Invest permission denied for this token or account",
					HttpStatus.FORBIDDEN.value()
			);
			case RESOURCE_EXHAUSTED -> new DomainException(
					TInvestErrorCodes.T_INVEST_RATE_LIMITED,
					"T-Invest API rate limit exceeded",
					HttpStatus.TOO_MANY_REQUESTS.value()
			);
			case DEADLINE_EXCEEDED -> new DomainException(
					TInvestErrorCodes.T_INVEST_TIMEOUT,
					"T-Invest API request timed out",
					HttpStatus.GATEWAY_TIMEOUT.value()
			);
			case NOT_FOUND -> new DomainException(
					TInvestErrorCodes.T_INVEST_ACCOUNT_NOT_FOUND,
					description == null ? "T-Invest account or resource not found" : description,
					HttpStatus.NOT_FOUND.value()
			);
			case INVALID_ARGUMENT, FAILED_PRECONDITION -> new DomainException(
					TInvestErrorCodes.T_INVEST_INVALID_RESPONSE,
					description == null ? "Invalid T-Invest API request or response" : description,
					HttpStatus.BAD_REQUEST.value()
			);
			case UNAVAILABLE, INTERNAL, UNKNOWN, ABORTED, DATA_LOSS -> new DomainException(
					TInvestErrorCodes.T_INVEST_API_UNAVAILABLE,
					"T-Invest API is temporarily unavailable",
					HttpStatus.BAD_GATEWAY.value()
			);
			default -> new DomainException(
					TInvestErrorCodes.T_INVEST_API_UNAVAILABLE,
					"T-Invest API error: " + code.name(),
					HttpStatus.BAD_GATEWAY.value()
			);
		};
	}

	public static boolean isRetryable(Throwable throwable) {
		Throwable root = unwrap(throwable);
		Status.Code code = null;
		if (root instanceof ServiceRuntimeException sre) {
			code = sre.getErrorType();
		}
		else if (root instanceof StatusRuntimeException sre) {
			code = sre.getStatus().getCode();
		}
		if (code == null) {
			return root instanceof TimeoutException || isTimeoutMessage(root);
		}
		return code == Status.Code.UNAVAILABLE
				|| code == Status.Code.DEADLINE_EXCEEDED
				|| code == Status.Code.RESOURCE_EXHAUSTED
				|| code == Status.Code.ABORTED;
	}

	private static Throwable unwrap(Throwable throwable) {
		Throwable current = throwable;
		while (current.getCause() != null && current.getCause() != current) {
			if (current instanceof ServiceRuntimeException || current instanceof StatusRuntimeException) {
				return current;
			}
			current = current.getCause();
		}
		return current;
	}

	private static boolean isTimeoutMessage(Throwable throwable) {
		String message = throwable.getMessage();
		return message != null && message.toLowerCase().contains("timed out");
	}

	private static String safeText(String value) {
		if (value == null || value.isBlank()) {
			return null;
		}
		String trimmed = value.trim();
		if (trimmed.length() > 400) {
			return trimmed.substring(0, 400);
		}
		return trimmed;
	}
}
