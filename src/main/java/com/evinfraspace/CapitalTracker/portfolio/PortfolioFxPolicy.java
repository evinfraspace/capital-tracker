package com.evinfraspace.CapitalTracker.portfolio;

import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

import com.evinfraspace.CapitalTracker.common.CurrencyCode;
import com.evinfraspace.CapitalTracker.common.error.DomainExceptions;
import com.evinfraspace.CapitalTracker.operation.PortfolioOperation;
import com.evinfraspace.CapitalTracker.portfolio.dto.PortfolioValueResponse;

/**
 * Domain policy for when aggregate portfolio metrics (change / history) may be computed
 * in the account reporting currency without FX conversion.
 *
 * <p>Start/end valuations being {@link PortfolioValuationStatus#COMPLETE} is not enough:
 * foreign-currency operations inside the period can net to zero cash and still must not be
 * summed as reporting-currency deposits, coupons, fees, etc.
 */
public final class PortfolioFxPolicy {

	private PortfolioFxPolicy() {
	}

	/**
	 * Requires every valuation snapshot to be aggregate-ready (no foreign buckets, non-null total).
	 */
	public static void requireAggregateValuationAvailable(PortfolioValueResponse... valuations) {
		for (PortfolioValueResponse value : valuations) {
			if (value == null) {
				continue;
			}
			if (value.valuationStatus() == PortfolioValuationStatus.FX_REQUIRED) {
				throw DomainExceptions.fxConversionRequired(value.unconvertedCurrencies());
			}
			if (value.totalValue() == null) {
				throw DomainExceptions.fxConversionRequired(value.unconvertedCurrencies());
			}
		}
	}

	/**
	 * Requires every cash-affecting operation in the collection to use the reporting currency.
	 * Foreign currencies are listed deterministically (enum name order, no duplicates).
	 */
	public static void requireReportingCurrencyOperations(
			CurrencyCode reportingCurrency,
			Collection<PortfolioOperation> operations
	) {
		Objects.requireNonNull(reportingCurrency, "reportingCurrency");
		if (operations == null || operations.isEmpty()) {
			return;
		}
		List<CurrencyCode> foreign = operations.stream()
				.filter(op -> CashFlowRules.affectsCash(op.getType()))
				.map(PortfolioOperation::getCurrency)
				.filter(currency -> currency != reportingCurrency)
				.distinct()
				.sorted(Comparator.comparing(Enum::name))
				.toList();
		if (!foreign.isEmpty()) {
			throw DomainExceptions.fxConversionRequired(foreign);
		}
	}
}
