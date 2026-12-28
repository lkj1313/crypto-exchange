package com.lkj.crypto_exchange.auth.web;

import com.lkj.crypto_exchange.auth.entity.UserStatus;
import com.lkj.crypto_exchange.auth.service.AuthService;
import java.time.Instant;

public record UserResponse(
	Long id,
	String email,
	UserStatus status,
	Instant createdAt
) {

	public static UserResponse from(AuthService.UserResult result) {
		return new UserResponse(result.id(), result.email(), result.status(), result.createdAt());
	}
}
