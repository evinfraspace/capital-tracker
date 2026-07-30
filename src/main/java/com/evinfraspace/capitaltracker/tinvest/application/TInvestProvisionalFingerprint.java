package com.evinfraspace.CapitalTracker.tinvest.application;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;

import com.evinfraspace.CapitalTracker.tinvest.domain.TInvestMoneyAmount;
import com.evinfraspace.CapitalTracker.tinvest.domain.TInvestOperationData;
import com.evinfraspace.CapitalTracker.tinvest.domain.TInvestTradeData;

/**
 * Provisional diagnostic fingerprint for discovery only — not a production stable ID.
 * <p>
 * Algorithm (documented, not for portfolio uniqueness or auto-deduplication):
 * <pre>
 *   SHA-256 hex of UTF-8 string:
 *   accountId|operationType|occurredAt|instrumentUid
 *   |paymentAmount|paymentCurrency|priceAmount|priceCurrency
 *   |commissionAmount|commissionCurrency|accruedInterestAmount|accruedInterestCurrency
 *   |quantity|quantityDone|tradeDetailsSorted
 * </pre>
 * Each trade detail is {@code tradeNumber|occurredAt|quantity|price|currency}, sorted
 * lexicographically so input collection order does not change the fingerprint.
 * Does not include {@code apiOperationId} or diagnostic payload.
 */
public final class TInvestProvisionalFingerprint {

	private TInvestProvisionalFingerprint() {
	}

	public static String compute(String externalAccountId, TInvestOperationData operation) {
		Objects.requireNonNull(operation, "operation");
		String payload = String.join("|",
				nullToEmpty(externalAccountId),
				nullToEmpty(operation.operationType()),
				formatInstant(operation.occurredAt()),
				nullToEmpty(operation.instrumentUid()),
				formatDecimal(operation.payment() == null ? null : operation.payment().value()),
				nullToEmpty(operation.payment() == null ? null : operation.payment().currency()),
				formatDecimal(operation.price() == null ? null : operation.price().value()),
				nullToEmpty(operation.price() == null ? null : operation.price().currency()),
				formatDecimal(operation.commission() == null ? null : operation.commission().value()),
				nullToEmpty(operation.commission() == null ? null : operation.commission().currency()),
				formatDecimal(operation.accruedInterest() == null ? null : operation.accruedInterest().value()),
				nullToEmpty(operation.accruedInterest() == null ? null : operation.accruedInterest().currency()),
				formatDecimal(operation.quantity()),
				formatDecimal(operation.quantityDone()),
				formatTradeDetails(operation.trades())
		);
		return sha256Hex(payload);
	}

	private static String formatTradeDetails(List<TInvestTradeData> trades) {
		if (trades == null || trades.isEmpty()) {
			return "";
		}
		List<String> details = new ArrayList<>(trades.size());
		for (TInvestTradeData trade : trades) {
			if (trade == null) {
				continue;
			}
			TInvestMoneyAmount price = trade.price();
			details.add(String.join("|",
					nullToEmpty(trade.tradeNumber()),
					formatInstant(trade.tradedAt()),
					formatDecimal(trade.quantity()),
					formatDecimal(price == null ? null : price.value()),
					nullToEmpty(price == null ? null : price.currency())
			));
		}
		details.sort(Comparator.naturalOrder());
		return details.stream().collect(Collectors.joining(";"));
	}

	private static String formatDecimal(BigDecimal value) {
		if (value == null) {
			return "";
		}
		return value.stripTrailingZeros().toPlainString();
	}

	private static String formatInstant(Instant instant) {
		return instant == null ? "" : instant.toString();
	}

	private static String nullToEmpty(String value) {
		return value == null ? "" : value.trim();
	}

	private static String sha256Hex(String value) {
		try {
			MessageDigest digest = MessageDigest.getInstance("SHA-256");
			byte[] hash = digest.digest(value.getBytes(StandardCharsets.UTF_8));
			return HexFormat.of().formatHex(hash);
		}
		catch (NoSuchAlgorithmException ex) {
			throw new IllegalStateException("SHA-256 not available", ex);
		}
	}
}
