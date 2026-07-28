package com.evinfraspace.CapitalTracker.account.dto;

import java.time.Instant;
import java.util.UUID;

import com.evinfraspace.CapitalTracker.account.BrokerAccount;
import com.evinfraspace.CapitalTracker.account.BrokerType;
import com.evinfraspace.CapitalTracker.common.CurrencyCode;

public record AccountResponse(
		UUID id,
		String name,
		BrokerType broker,
		CurrencyCode baseCurrency,
		Instant createdAt
) {
	public static AccountResponse from(BrokerAccount account) {
		return new AccountResponse(
				account.getId(),
				account.getName(),
				account.getBroker(),
				account.getBaseCurrency(),
				account.getCreatedAt()
		);
	}
}
