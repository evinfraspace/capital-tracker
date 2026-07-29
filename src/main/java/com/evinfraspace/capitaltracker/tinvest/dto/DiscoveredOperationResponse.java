package com.evinfraspace.CapitalTracker.tinvest.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.evinfraspace.CapitalTracker.operation.OperationType;
import com.evinfraspace.CapitalTracker.tinvest.domain.MappingStatus;
import com.evinfraspace.CapitalTracker.tinvest.domain.StableIdKind;

public record DiscoveredOperationResponse(
		UUID id,
		int pageNumber,
		int rowNumber,
		String cursor,
		String apiOperationId,
		String parentOperationId,
		String operationType,
		Integer apiOperationTypeCode,
		String state,
		String description,
		Instant occurredAt,
		String instrumentUid,
		String positionUid,
		String figi,
		String ticker,
		String classCode,
		BigDecimal paymentAmount,
		String paymentCurrency,
		BigDecimal priceAmount,
		String priceCurrency,
		BigDecimal commissionAmount,
		String commissionCurrency,
		BigDecimal accruedInterestAmount,
		String accruedInterestCurrency,
		BigDecimal quantity,
		BigDecimal quantityDone,
		String currency,
		String tradeNumbers,
		int tradeCount,
		int childOperationCount,
		List<DiscoveredTradeResponse> trades,
		Map<String, Object> discoveredInstrument,
		MappingStatus mappingStatus,
		OperationType suggestedCapitalTrackerType,
		String mappingMessage,
		String rawPayload,
		Boolean rawPayloadTruncated,
		String provisionalFingerprint,
		StableIdKind fingerprintKind,
		UUID linkedInstrumentId
) {
}
