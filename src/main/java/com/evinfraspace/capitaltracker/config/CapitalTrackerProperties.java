package com.evinfraspace.CapitalTracker.config;

import java.time.Duration;
import java.time.ZoneId;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.NestedConfigurationProperty;

@ConfigurationProperties(prefix = "capital-tracker")
public class CapitalTrackerProperties {

	/**
	 * Zone used for HTML local date-time and calendar end-of-day valuation.
	 * Override with {@code CAPITAL_TRACKER_TIME_ZONE} or {@code capital-tracker.time-zone}.
	 */
	private ZoneId timeZone = ZoneId.of("Europe/Helsinki");

	@NestedConfigurationProperty
	private final ImportProperties importSettings = new ImportProperties();

	@NestedConfigurationProperty
	private final TInvestProperties tInvest = new TInvestProperties();

	public ZoneId getTimeZone() {
		return timeZone;
	}

	public void setTimeZone(ZoneId timeZone) {
		this.timeZone = timeZone;
	}

	public ImportProperties getImport() {
		return importSettings;
	}

	public TInvestProperties getTInvest() {
		return tInvest;
	}

	public static class ImportProperties {

		/**
		 * Maximum number of operations accepted in one import batch (preview).
		 */
		private int maxBatchSize = 5000;

		/**
		 * Maximum length of diagnostic {@code rawPayload} stored per import row.
		 */
		private int maxRawPayloadLength = 8192;

		public int getMaxBatchSize() {
			return maxBatchSize;
		}

		public void setMaxBatchSize(int maxBatchSize) {
			this.maxBatchSize = maxBatchSize;
		}

		public int getMaxRawPayloadLength() {
			return maxRawPayloadLength;
		}

		public void setMaxRawPayloadLength(int maxRawPayloadLength) {
			this.maxRawPayloadLength = maxRawPayloadLength;
		}
	}

	/**
	 * Read-only T-Invest discovery settings. Token is never persisted; only from env.
	 */
	public static class TInvestProperties {

		private boolean enabled = false;

		/**
		 * Read-only API token. Bound from {@code T_INVEST_TOKEN} / {@code capital-tracker.t-invest.token}.
		 * Never logged or returned via API/HTML.
		 */
		private String token = "";

		private String environment = "PRODUCTION";

		private Duration requestTimeout = Duration.ofSeconds(30);

		private int maxPages = 100;

		private int maxOperations = 10_000;

		private int maxRawPayloadLength = 8192;

		/**
		 * Page size for GetOperationsByCursor. Official API max is 1000.
		 */
		private int pageLimit = 1000;

		/**
		 * Max operations allowed in a discovery export when {@code includeRawPayload=true}.
		 * Exceeding returns {@code T_INVEST_EXPORT_LIMIT_EXCEEDED} (HTTP 413).
		 */
		private int exportMaxOperationsWithRaw = 1000;

		/**
		 * Max total raw payload bytes in a discovery export when {@code includeRawPayload=true}.
		 * Exceeding returns {@code T_INVEST_EXPORT_LIMIT_EXCEEDED} (HTTP 413).
		 */
		private int exportMaxTotalRawBytes = 5_242_880;

		/**
		 * Max instruments processed in one market-price sync request.
		 */
		private int marketPriceMaxInstruments = 100;

		/**
		 * Max calendar days per GetCandles request (DAY interval). Longer ranges are chunked.
		 */
		private int marketPriceMaxChunkDays = 365;

		public boolean isEnabled() {
			return enabled;
		}

		public void setEnabled(boolean enabled) {
			this.enabled = enabled;
		}

		public String getToken() {
			return token;
		}

		public void setToken(String token) {
			this.token = token;
		}

		public boolean isTokenPresent() {
			return token != null && !token.isBlank();
		}

		public String getEnvironment() {
			return environment;
		}

		public void setEnvironment(String environment) {
			this.environment = environment;
		}

		public Duration getRequestTimeout() {
			return requestTimeout;
		}

		public void setRequestTimeout(Duration requestTimeout) {
			this.requestTimeout = requestTimeout;
		}

		public int getMaxPages() {
			return maxPages;
		}

		public void setMaxPages(int maxPages) {
			this.maxPages = maxPages;
		}

		public int getMaxOperations() {
			return maxOperations;
		}

		public void setMaxOperations(int maxOperations) {
			this.maxOperations = maxOperations;
		}

		public int getMaxRawPayloadLength() {
			return maxRawPayloadLength;
		}

		public void setMaxRawPayloadLength(int maxRawPayloadLength) {
			this.maxRawPayloadLength = maxRawPayloadLength;
		}

		public int getPageLimit() {
			return pageLimit;
		}

		public void setPageLimit(int pageLimit) {
			this.pageLimit = pageLimit;
		}

		public int getExportMaxOperationsWithRaw() {
			return exportMaxOperationsWithRaw;
		}

		public void setExportMaxOperationsWithRaw(int exportMaxOperationsWithRaw) {
			this.exportMaxOperationsWithRaw = exportMaxOperationsWithRaw;
		}

		public int getExportMaxTotalRawBytes() {
			return exportMaxTotalRawBytes;
		}

		public void setExportMaxTotalRawBytes(int exportMaxTotalRawBytes) {
			this.exportMaxTotalRawBytes = exportMaxTotalRawBytes;
		}

		public int getMarketPriceMaxInstruments() {
			return marketPriceMaxInstruments;
		}

		public void setMarketPriceMaxInstruments(int marketPriceMaxInstruments) {
			this.marketPriceMaxInstruments = marketPriceMaxInstruments;
		}

		public int getMarketPriceMaxChunkDays() {
			return marketPriceMaxChunkDays;
		}

		public void setMarketPriceMaxChunkDays(int marketPriceMaxChunkDays) {
			this.marketPriceMaxChunkDays = marketPriceMaxChunkDays;
		}

		@Override
		public String toString() {
			return "TInvestProperties{enabled=" + enabled
					+ ", tokenPresent=" + isTokenPresent()
					+ ", environment='" + environment + '\''
					+ ", requestTimeout=" + requestTimeout
					+ ", maxPages=" + maxPages
					+ ", maxOperations=" + maxOperations
					+ ", maxRawPayloadLength=" + maxRawPayloadLength
					+ ", pageLimit=" + pageLimit
					+ ", exportMaxOperationsWithRaw=" + exportMaxOperationsWithRaw
					+ ", exportMaxTotalRawBytes=" + exportMaxTotalRawBytes
					+ ", marketPriceMaxInstruments=" + marketPriceMaxInstruments
					+ ", marketPriceMaxChunkDays=" + marketPriceMaxChunkDays
					+ '}';
		}
	}
}
