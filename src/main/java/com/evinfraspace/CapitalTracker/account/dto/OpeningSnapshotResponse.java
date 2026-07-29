package com.evinfraspace.CapitalTracker.account.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.evinfraspace.CapitalTracker.account.AccountOpeningCashBalance;
import com.evinfraspace.CapitalTracker.account.AccountOpeningPosition;
import com.evinfraspace.CapitalTracker.account.AccountOpeningSnapshot;
import com.evinfraspace.CapitalTracker.account.OpeningSnapshotSource;
import com.evinfraspace.CapitalTracker.common.CurrencyCode;
import com.evinfraspace.CapitalTracker.common.MoneyMath;

public record OpeningSnapshotResponse(
		UUID id,
		UUID brokerAccountId,
		Instant effectiveAt,
		OpeningSnapshotSource source,
		String note,
		Long version,
		Instant createdAt,
		Instant updatedAt,
		List<CashBalanceResponse> cashBalances,
		List<PositionResponse> positions
) {

	public static OpeningSnapshotResponse from(AccountOpeningSnapshot snapshot) {
		List<CashBalanceResponse> cash = snapshot.getCashBalances().stream()
				.map(CashBalanceResponse::from)
				.toList();
		List<PositionResponse> positions = snapshot.getPositions().stream()
				.map(PositionResponse::from)
				.toList();
		return new OpeningSnapshotResponse(
				snapshot.getId(),
				snapshot.getBrokerAccountId(),
				snapshot.getEffectiveAt(),
				snapshot.getSource(),
				snapshot.getNote(),
				snapshot.getVersion(),
				snapshot.getCreatedAt(),
				snapshot.getUpdatedAt(),
				cash,
				positions
		);
	}

	public record CashBalanceResponse(
			UUID id,
			CurrencyCode currency,
			BigDecimal amount
	) {
		public static CashBalanceResponse from(AccountOpeningCashBalance balance) {
			return new CashBalanceResponse(
					balance.getId(),
					balance.getCurrency(),
					MoneyMath.money(balance.getAmount())
			);
		}
	}

	public record PositionResponse(
			UUID id,
			UUID instrumentId,
			BigDecimal quantity,
			BigDecimal valuationUnitPrice
	) {
		public static PositionResponse from(AccountOpeningPosition position) {
			return new PositionResponse(
					position.getId(),
					position.getInstrumentId(),
					MoneyMath.quantity(position.getQuantity()),
					MoneyMath.price(position.getValuationUnitPrice())
			);
		}
	}
}
