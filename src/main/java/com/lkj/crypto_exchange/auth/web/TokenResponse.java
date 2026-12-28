package com.lkj.crypto_exchange.auth.web;

import com.lkj.crypto_exchange.auth.service.AuthService;

public record TokenResponse(
	String tokenType,
	String accessToken,
	String refreshToken,
	long expiresIn
) {

	public static TokenResponse from(AuthService.TokenResult result) {
		return new TokenResponse(
			result.tokenType(),
			result.accessToken(),
			result.refreshToken(),
			result.expiresIn()
		);
	}
}
