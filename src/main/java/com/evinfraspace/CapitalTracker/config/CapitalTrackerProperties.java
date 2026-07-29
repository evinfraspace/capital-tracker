package com.evinfraspace.CapitalTracker.config;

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

	public ZoneId getTimeZone() {
		return timeZone;
	}

	public void setTimeZone(ZoneId timeZone) {
		this.timeZone = timeZone;
	}

	public ImportProperties getImport() {
		return importSettings;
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
}
