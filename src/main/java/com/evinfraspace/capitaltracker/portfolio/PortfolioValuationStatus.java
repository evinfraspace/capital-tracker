package com.evinfraspace.CapitalTracker.portfolio;

/**
 * Whether portfolio aggregates can be expressed in the account reporting currency without FX.
 */
public enum PortfolioValuationStatus {
	/** All non-zero cash and position market values are in the reporting currency. */
	COMPLETE,
	/** Non-zero value exists in a currency other than the reporting currency; FX required. */
	FX_REQUIRED
}
