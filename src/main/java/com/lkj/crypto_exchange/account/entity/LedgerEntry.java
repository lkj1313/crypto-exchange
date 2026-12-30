package com.lkj.crypto_exchange.account.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Getter
@Entity
@Table(name = "ledger_entries")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class LedgerEntry {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "account_id", nullable = false, updatable = false)
	private Long accountId;

	@Column(name = "delta_available", nullable = false, updatable = false, precision = 24, scale = 8)
	private BigDecimal deltaAvailable;

	@Column(name = "delta_locked", nullable = false, updatable = false, precision = 24, scale = 8)
	private BigDecimal deltaLocked;

	@Enumerated(EnumType.STRING)
	@Column(name = "entry_type", nullable = false, updatable = false, length = 24)
	private LedgerEntryType entryType;

	@Enumerated(EnumType.STRING)
	@Column(name = "ref_type", nullable = false, updatable = false, length = 24)
	private LedgerRefType refType;

	@Column(name = "ref_id", updatable = false)
	private Long refId;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	private LedgerEntry(
		Long accountId,
		BigDecimal deltaAvailable,
		BigDecimal deltaLocked,
		LedgerEntryType entryType,
		LedgerRefType refType,
		Long refId,
		Instant createdAt
	) {
		this.accountId = accountId;
		this.deltaAvailable = deltaAvailable.setScale(Account.AMOUNT_SCALE, RoundingMode.UNNECESSARY);
		this.deltaLocked = deltaLocked.setScale(Account.AMOUNT_SCALE, RoundingMode.UNNECESSARY);
		this.entryType = entryType;
		this.refType = refType;
		this.refId = refId;
		this.createdAt = createdAt;
	}

	public static LedgerEntry of(
		Long accountId,
		BigDecimal deltaAvailable,
		BigDecimal deltaLocked,
		LedgerEntryType entryType,
		LedgerRefType refType,
		Long refId
	) {
		return new LedgerEntry(
			accountId,
			deltaAvailable,
			deltaLocked,
			entryType,
			refType,
			refId,
			Instant.now()
		);
	}
}
