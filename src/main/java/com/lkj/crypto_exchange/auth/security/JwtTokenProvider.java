package com.lkj.crypto_exchange.auth.security;

import com.lkj.crypto_exchange.common.error.BusinessException;
import com.lkj.crypto_exchange.common.error.ErrorCode;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Date;
import java.util.HexFormat;
import javax.crypto.SecretKey;
import org.springframework.stereotype.Component;

@Component
public class JwtTokenProvider {

	private static final int REFRESH_TOKEN_BYTES = 32;

	private final JwtProperties properties;
	private final SecretKey secretKey;
	private final SecureRandom secureRandom = new SecureRandom();

	public JwtTokenProvider(JwtProperties properties) {
		this.properties = properties;
		this.secretKey = Keys.hmacShaKeyFor(properties.secret().getBytes(StandardCharsets.UTF_8));
	}

	public String createAccessToken(Long userId) {
		Instant now = Instant.now();
		Instant expiry = now.plus(properties.accessTokenExpiration());
		return Jwts.builder()
			.subject(String.valueOf(userId))
			.issuedAt(Date.from(now))
			.expiration(Date.from(expiry))
			.signWith(secretKey, Jwts.SIG.HS256)
			.compact();
	}

	public Long parseUserId(String token) {
		try {
			String subject = Jwts.parser()
				.verifyWith(secretKey)
				.build()
				.parseSignedClaims(token)
				.getPayload()
				.getSubject();
			return Long.parseLong(subject);
		} catch (JwtException | IllegalArgumentException e) {
			throw new BusinessException(ErrorCode.UNAUTHORIZED, "유효하지 않거나 만료된 토큰입니다.");
		}
	}

	public String generateRefreshToken() {
		byte[] bytes = new byte[REFRESH_TOKEN_BYTES];
		secureRandom.nextBytes(bytes);
		return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
	}

	public String hashRefreshToken(String rawToken) {
		try {
			MessageDigest digest = MessageDigest.getInstance("SHA-256");
			byte[] hashed = digest.digest(rawToken.getBytes(StandardCharsets.UTF_8));
			return HexFormat.of().formatHex(hashed);
		} catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException("SHA-256 algorithm not available", e);
		}
	}

	public Duration refreshTokenExpiration() {
		return properties.refreshTokenExpiration();
	}

	public long accessTokenExpirationSeconds() {
		return properties.accessTokenExpiration().toSeconds();
	}
}
