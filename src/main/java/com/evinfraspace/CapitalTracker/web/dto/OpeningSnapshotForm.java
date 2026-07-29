package com.evinfraspace.CapitalTracker.web.dto;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * MVC form model for create/replace opening snapshot with dynamic cash/position rows.
 * Numeric and currency fields are strings so empty dynamic rows bind without type errors.
 */
public class OpeningSnapshotForm {

	private String effectiveAtLocal;
	private String note;
	private List<CashRow> cashBalances = new ArrayList<>();
	private List<PositionRow> positions = new ArrayList<>();

	public String getEffectiveAtLocal() {
		return effectiveAtLocal;
	}

	public void setEffectiveAtLocal(String effectiveAtLocal) {
		this.effectiveAtLocal = effectiveAtLocal;
	}

	public String getNote() {
		return note;
	}

	public void setNote(String note) {
		this.note = note;
	}

	public List<CashRow> getCashBalances() {
		return cashBalances;
	}

	public void setCashBalances(List<CashRow> cashBalances) {
		this.cashBalances = cashBalances == null ? new ArrayList<>() : cashBalances;
	}

	public List<PositionRow> getPositions() {
		return positions;
	}

	public void setPositions(List<PositionRow> positions) {
		this.positions = positions == null ? new ArrayList<>() : positions;
	}

	public static class CashRow {
		private String currency;
		private String amount;

		public CashRow() {
		}

		public CashRow(String currency, String amount) {
			this.currency = currency;
			this.amount = amount;
		}

		public String getCurrency() {
			return currency;
		}

		public void setCurrency(String currency) {
			this.currency = currency;
		}

		public String getAmount() {
			return amount;
		}

		public void setAmount(String amount) {
			this.amount = amount;
		}

		public boolean isCompletelyEmpty() {
			return isBlank(currency) && isBlank(amount);
		}

		public boolean isPartiallyFilled() {
			return isBlank(currency) != isBlank(amount);
		}
	}

	public static class PositionRow {
		private String instrumentId;
		private String quantity;
		private String valuationUnitPrice;

		public PositionRow() {
		}

		public PositionRow(String instrumentId, String quantity, String valuationUnitPrice) {
			this.instrumentId = instrumentId;
			this.quantity = quantity;
			this.valuationUnitPrice = valuationUnitPrice;
		}

		public String getInstrumentId() {
			return instrumentId;
		}

		public void setInstrumentId(String instrumentId) {
			this.instrumentId = instrumentId;
		}

		public String getQuantity() {
			return quantity;
		}

		public void setQuantity(String quantity) {
			this.quantity = quantity;
		}

		public String getValuationUnitPrice() {
			return valuationUnitPrice;
		}

		public void setValuationUnitPrice(String valuationUnitPrice) {
			this.valuationUnitPrice = valuationUnitPrice;
		}

		public boolean isCompletelyEmpty() {
			return isBlank(instrumentId) && isBlank(quantity) && isBlank(valuationUnitPrice);
		}

		public boolean isPartiallyFilled() {
			boolean any = !isBlank(instrumentId) || !isBlank(quantity) || !isBlank(valuationUnitPrice);
			boolean all = !isBlank(instrumentId) && !isBlank(quantity) && !isBlank(valuationUnitPrice);
			return any && !all;
		}
	}

	private static boolean isBlank(String value) {
		return value == null || value.isBlank();
	}
}
