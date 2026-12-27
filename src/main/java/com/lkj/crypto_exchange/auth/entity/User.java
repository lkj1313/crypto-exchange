package com.lkj.crypto_exchange.auth.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.Locale;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Getter
@Entity
@Table(name = "users")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class User {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(nullable = false, unique = true, length = 120)
	private String email;

	@Column(name = "password_hash", nullable = false, length = 255)
	private String passwordHash;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 16)
	private UserStatus status;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	private User(String email, String passwordHash, UserStatus status, Instant createdAt) {
		this.email = email;
		this.passwordHash = passwordHash;
		this.status = status;
		this.createdAt = createdAt;
	}

	public static User create(String email, String passwordHash) {
		return new User(
			email.trim().toLowerCase(Locale.ROOT),
			passwordHash,
			UserStatus.ACTIVE,
			Instant.now()
		);
	}

	public boolean isActive() {
		return this.status == UserStatus.ACTIVE;
	}
}
