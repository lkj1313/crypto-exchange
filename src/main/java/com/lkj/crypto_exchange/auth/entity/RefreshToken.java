package com.lkj.crypto_exchange.auth.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Getter
@Entity
@Table(name = "refresh_tokens")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class RefreshToken {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "user_id", nullable = false)
	private Long userId;

	@Column(name = "family_id", nullable = false, length = 36, columnDefinition = "CHAR(36)")
	private String familyId;

	@Column(name = "token_hash", nullable = false, unique = true, length = 64, columnDefinition = "CHAR(64)")
	private String tokenHash;

	@Column(nullable = false)
	private boolean revoked;

	@Column(name = "expires_at", nullable = false)
	private Instant expiresAt;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	private RefreshToken(Long userId, String familyId, String tokenHash, Instant expiresAt, Instant createdAt) {
		this.userId = userId;
		this.familyId = familyId;
		this.tokenHash = tokenHash;
		this.revoked = false;
		this.expiresAt = expiresAt;
		this.createdAt = createdAt;
	}

	public static RefreshToken issue(Long userId, String familyId, String tokenHash, Instant expiresAt) {
		return new RefreshToken(userId, familyId, tokenHash, expiresAt, Instant.now());
	}

	public void revoke() {
		this.revoked = true;
	}

	public boolean isExpired(Instant now) {
		return !this.expiresAt.isAfter(now);
	}
}
