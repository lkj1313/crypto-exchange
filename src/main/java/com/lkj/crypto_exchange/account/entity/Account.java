package com.lkj.crypto_exchange.account.entity;

import com.lkj.crypto_exchange.asset.Asset;
import com.lkj.crypto_exchange.common.error.BusinessException;
import com.lkj.crypto_exchange.common.error.ErrorCode;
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
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Getter
@Entity
@Table(name = "accounts")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Account {

	public static final int AMOUNT_SCALE = 8;
	private static final BigDecimal ZERO = BigDecimal.ZERO.setScale(AMOUNT_SCALE, RoundingMode.UNNECESSARY);

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "user_id", nullable = false)
	private Long userId;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 16)
	private Asset asset;

	@Column(nullable = false, precision = 24, scale = 8)
	private BigDecimal available;

	@Column(nullable = false, precision = 24, scale = 8)
	private BigDecimal locked;

	private Account(Long userId, Asset asset, BigDecimal available, BigDecimal locked) {
		this.userId = userId;
		this.asset = asset;
		this.available = available;
		this.locked = locked;
	}

	public static Account open(Long userId, Asset asset) {
		return new Account(userId, asset, ZERO, ZERO);
	}

	public void deposit(BigDecimal amount) {
		BigDecimal normalized = validatePositive(amount);
		this.available = this.available.add(normalized);
	}

	public void lock(BigDecimal amount) {
		BigDecimal normalized = validatePositive(amount);
		if (this.available.compareTo(normalized) < 0) {
			throw new BusinessException(ErrorCode.INSUFFICIENT_BALANCE);
		}
		this.available = this.available.subtract(normalized);
		this.locked = this.locked.add(normalized);
	}

	public void unlock(BigDecimal amount) {
		BigDecimal normalized = validatePositive(amount);
		if (this.locked.compareTo(normalized) < 0) {
			throw new IllegalStateException("동결 잔고가 부족합니다. accountId=" + id);
		}
		this.locked = this.locked.subtract(normalized);
		this.available = this.available.add(normalized);
	}

	public void deductLocked(BigDecimal amount) {
		BigDecimal normalized = validatePositive(amount);
		if (this.locked.compareTo(normalized) < 0) {
			throw new IllegalStateException("차감할 동결 잔고가 부족합니다. accountId=" + id);
		}
		this.locked = this.locked.subtract(normalized);
	}

	public void creditAvailable(BigDecimal amount) {
		BigDecimal normalized = validatePositive(amount);
		this.available = this.available.add(normalized);
	}

	private BigDecimal validatePositive(BigDecimal amount) {
		if (amount == null || amount.compareTo(BigDecimal.ZERO) <= 0) {
			throw new BusinessException(ErrorCode.INVALID_INPUT, "금액은 0보다 커야 합니다.");
		}
		BigDecimal stripped = amount.stripTrailingZeros();
		if (stripped.scale() > AMOUNT_SCALE) {
			throw new BusinessException(ErrorCode.INVALID_INPUT, "소수점은 최대 8자리까지 허용됩니다.");
		}
		return stripped.setScale(AMOUNT_SCALE, RoundingMode.UNNECESSARY);
	}
}
