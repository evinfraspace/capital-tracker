package com.evinfraspace.CapitalTracker.account;

import java.math.BigDecimal;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Component;

import com.evinfraspace.CapitalTracker.common.CurrencyCode;
import com.evinfraspace.CapitalTracker.instrument.Instrument;
import com.evinfraspace.CapitalTracker.portfolio.OpeningPortfolioState;
import com.evinfraspace.CapitalTracker.portfolio.OpeningPositionState;

@Component
public class OpeningPortfolioStateFactory {

	public OpeningPortfolioState empty() {
		return OpeningPortfolioState.empty();
	}

	public OpeningPortfolioState fromSnapshot(
			AccountOpeningSnapshot snapshot,
			Map<UUID, Instrument> instrumentsById
	) {
		if (snapshot == null) {
			return OpeningPortfolioState.empty();
		}
		Map<CurrencyCode, BigDecimal> cash = new EnumMap<>(CurrencyCode.class);
		for (AccountOpeningCashBalance balance : snapshot.getCashBalances()) {
			cash.put(balance.getCurrency(), balance.getAmount());
		}
		Map<UUID, OpeningPositionState> positions = new LinkedHashMap<>();
		for (AccountOpeningPosition position : snapshot.getPositions()) {
			Instrument instrument = instrumentsById.get(position.getInstrumentId());
			if (instrument == null) {
				throw new IllegalStateException("Instrument missing for opening position: " + position.getInstrumentId());
			}
			positions.put(
					position.getInstrumentId(),
					new OpeningPositionState(
							position.getInstrumentId(),
							position.getQuantity(),
							position.getValuationUnitPrice(),
							instrument.getCurrency()
					)
			);
		}
		return new OpeningPortfolioState(snapshot.getEffectiveAt(), cash, positions);
	}

	public OpeningPortfolioState fromOptional(
			Optional<AccountOpeningSnapshot> snapshot,
			Map<UUID, Instrument> instrumentsById
	) {
		return snapshot.map(s -> fromSnapshot(s, instrumentsById)).orElseGet(this::empty);
	}
}
