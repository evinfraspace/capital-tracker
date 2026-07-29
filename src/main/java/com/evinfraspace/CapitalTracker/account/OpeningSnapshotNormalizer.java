package com.evinfraspace.CapitalTracker.account;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.springframework.stereotype.Component;

import com.evinfraspace.CapitalTracker.account.dto.UpsertOpeningSnapshotRequest;
import com.evinfraspace.CapitalTracker.common.CurrencyCode;
import com.evinfraspace.CapitalTracker.common.MoneyMath;
import com.evinfraspace.CapitalTracker.common.error.DomainExceptions;
import com.evinfraspace.CapitalTracker.instrument.Instrument;
import com.evinfraspace.CapitalTracker.portfolio.OpeningPositionState;

/**
 * Normalizes opening snapshot monetary values with {@link MoneyMath} before domain validation.
 */
@Component
public class OpeningSnapshotNormalizer {

	public NormalizedOpeningCashBalance normalizeCash(UpsertOpeningSnapshotRequest.CashBalanceRequest request) {
		if (request == null || request.currency() == null) {
			throw DomainExceptions.openingSnapshotCashInvalid("Cash currency is required");
		}
		if (request.amount() == null) {
			throw DomainExceptions.openingSnapshotCashInvalid(
					"Opening cash amount is required for currency " + request.currency()
			);
		}
		BigDecimal normalizedAmount = MoneyMath.money(request.amount());
		if (normalizedAmount.signum() <= 0) {
			throw DomainExceptions.openingSnapshotCashInvalid(
					"Opening cash amount for currency " + request.currency()
							+ " is zero after monetary rounding (input=" + request.amount()
							+ ", normalized=" + normalizedAmount + ")"
			);
		}
		return new NormalizedOpeningCashBalance(request.currency(), normalizedAmount);
	}

	public NormalizedOpeningPosition normalizePosition(
			UpsertOpeningSnapshotRequest.PositionRequest request,
			Instrument instrument
	) {
		if (request == null || request.instrumentId() == null) {
			throw DomainExceptions.openingSnapshotPositionInvalid("instrumentId is required");
		}
		if (instrument == null) {
			throw DomainExceptions.notFound("Instrument not found: " + request.instrumentId());
		}
		if (request.quantity() == null) {
			throw DomainExceptions.openingSnapshotPositionInvalid(
					"Opening position quantity is required for instrument " + request.instrumentId()
			);
		}
		if (request.valuationUnitPrice() == null) {
			throw DomainExceptions.openingSnapshotPositionInvalid(
					"Opening valuationUnitPrice is required for instrument " + request.instrumentId()
			);
		}

		BigDecimal normalizedQuantity = MoneyMath.quantity(request.quantity());
		BigDecimal normalizedValuationUnitPrice = MoneyMath.price(request.valuationUnitPrice());

		if (normalizedQuantity.signum() <= 0) {
			throw DomainExceptions.openingSnapshotPositionInvalid(
					"Opening position quantity for instrument " + request.instrumentId()
							+ " is zero after quantity rounding (input=" + request.quantity()
							+ ", normalized=" + normalizedQuantity + ")"
			);
		}
		if (normalizedValuationUnitPrice.signum() <= 0) {
			throw DomainExceptions.openingSnapshotPositionInvalid(
					"Opening valuationUnitPrice for instrument " + request.instrumentId()
							+ " is zero after price rounding (input=" + request.valuationUnitPrice()
							+ ", normalized=" + normalizedValuationUnitPrice + ")"
			);
		}

		return new NormalizedOpeningPosition(
				request.instrumentId(),
				normalizedQuantity,
				normalizedValuationUnitPrice,
				instrument.getCurrency()
		);
	}

	public Map<CurrencyCode, BigDecimal> normalizeCashBalances(
			List<UpsertOpeningSnapshotRequest.CashBalanceRequest> cashRequests
	) {
		List<UpsertOpeningSnapshotRequest.CashBalanceRequest> requests =
				cashRequests == null ? List.of() : cashRequests;
		Map<CurrencyCode, BigDecimal> cashByCurrency = new EnumMap<>(CurrencyCode.class);
		Set<CurrencyCode> seenCurrencies = new HashSet<>();
		for (UpsertOpeningSnapshotRequest.CashBalanceRequest cash : requests) {
			NormalizedOpeningCashBalance normalized = normalizeCash(cash);
			if (!seenCurrencies.add(normalized.currency())) {
				throw DomainExceptions.openingSnapshotDuplicateCurrency(normalized.currency());
			}
			cashByCurrency.put(normalized.currency(), normalized.amount());
		}
		return cashByCurrency;
	}

	public Map<UUID, OpeningPositionState> normalizePositions(
			List<UpsertOpeningSnapshotRequest.PositionRequest> positionRequests,
			Map<UUID, Instrument> instrumentsById
	) {
		List<UpsertOpeningSnapshotRequest.PositionRequest> requests =
				positionRequests == null ? List.of() : positionRequests;
		Map<UUID, OpeningPositionState> positions = new LinkedHashMap<>();
		Set<UUID> seenInstruments = new HashSet<>();
		for (UpsertOpeningSnapshotRequest.PositionRequest position : requests) {
			if (position == null || position.instrumentId() == null) {
				throw DomainExceptions.openingSnapshotPositionInvalid("instrumentId is required");
			}
			if (!seenInstruments.add(position.instrumentId())) {
				throw DomainExceptions.openingSnapshotDuplicateInstrument(position.instrumentId());
			}
			Instrument instrument = instrumentsById.get(position.instrumentId());
			NormalizedOpeningPosition normalized = normalizePosition(position, instrument);
			positions.put(
					normalized.instrumentId(),
					new OpeningPositionState(
							normalized.instrumentId(),
							normalized.quantity(),
							normalized.valuationUnitPrice(),
							normalized.currency()
					)
			);
		}
		return positions;
	}

	public List<UUID> collectInstrumentIds(List<UpsertOpeningSnapshotRequest.PositionRequest> positionRequests) {
		if (positionRequests == null || positionRequests.isEmpty()) {
			return List.of();
		}
		List<UUID> ids = new ArrayList<>();
		for (UpsertOpeningSnapshotRequest.PositionRequest position : positionRequests) {
			if (position != null && position.instrumentId() != null) {
				ids.add(position.instrumentId());
			}
		}
		return ids;
	}

	public record NormalizedOpeningCashBalance(
			CurrencyCode currency,
			BigDecimal amount
	) {
	}

	public record NormalizedOpeningPosition(
			UUID instrumentId,
			BigDecimal quantity,
			BigDecimal valuationUnitPrice,
			CurrencyCode currency
	) {
	}
}
