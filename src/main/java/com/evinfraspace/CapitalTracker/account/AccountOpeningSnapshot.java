package com.evinfraspace.CapitalTracker.account;

import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

@Entity
@Table(name = "account_opening_snapshot")
public class AccountOpeningSnapshot {

	@Id
	private UUID id;

	@Column(name = "broker_account_id", nullable = false)
	private UUID brokerAccountId;

	@Column(name = "effective_at", nullable = false)
	private Instant effectiveAt;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 64)
	private OpeningSnapshotSource source;

	@Column(length = 1024)
	private String note;

	@Version
	@Column(nullable = false)
	private Long version;

	@Column(name = "created_at", nullable = false)
	private Instant createdAt;

	@Column(name = "updated_at", nullable = false)
	private Instant updatedAt;

	@OneToMany(mappedBy = "openingSnapshot", cascade = CascadeType.ALL, orphanRemoval = true)
	private Set<AccountOpeningCashBalance> cashBalances = new LinkedHashSet<>();

	@OneToMany(mappedBy = "openingSnapshot", cascade = CascadeType.ALL, orphanRemoval = true)
	private Set<AccountOpeningPosition> positions = new LinkedHashSet<>();

	protected AccountOpeningSnapshot() {
	}

	public AccountOpeningSnapshot(
			UUID id,
			UUID brokerAccountId,
			Instant effectiveAt,
			OpeningSnapshotSource source,
			String note,
			Instant createdAt
	) {
		this.id = id;
		this.brokerAccountId = brokerAccountId;
		this.effectiveAt = effectiveAt;
		this.source = source;
		this.note = note;
		this.createdAt = createdAt;
		this.updatedAt = createdAt;
	}

	public UUID getId() {
		return id;
	}

	public UUID getBrokerAccountId() {
		return brokerAccountId;
	}

	public Instant getEffectiveAt() {
		return effectiveAt;
	}

	public void setEffectiveAt(Instant effectiveAt) {
		this.effectiveAt = effectiveAt;
	}

	public OpeningSnapshotSource getSource() {
		return source;
	}

	public void setSource(OpeningSnapshotSource source) {
		this.source = source;
	}

	public String getNote() {
		return note;
	}

	public void setNote(String note) {
		this.note = note;
	}

	public Long getVersion() {
		return version;
	}

	public Instant getCreatedAt() {
		return createdAt;
	}

	public Instant getUpdatedAt() {
		return updatedAt;
	}

	public void setUpdatedAt(Instant updatedAt) {
		this.updatedAt = updatedAt;
	}

	public Set<AccountOpeningCashBalance> getCashBalances() {
		return cashBalances;
	}

	public Set<AccountOpeningPosition> getPositions() {
		return positions;
	}

	public void replaceCashBalances(List<AccountOpeningCashBalance> next) {
		cashBalances.clear();
		for (AccountOpeningCashBalance balance : next) {
			balance.setOpeningSnapshot(this);
			cashBalances.add(balance);
		}
	}

	public void replacePositions(List<AccountOpeningPosition> next) {
		positions.clear();
		for (AccountOpeningPosition position : next) {
			position.setOpeningSnapshot(this);
			positions.add(position);
		}
	}
}
