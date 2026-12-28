package com.lkj.crypto_exchange.auth.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.lkj.crypto_exchange.common.error.BusinessException;
import com.lkj.crypto_exchange.common.error.ErrorCode;
import java.time.Duration;
import org.junit.jupiter.api.Test;

class JwtTokenProviderTest {

	private static final String TEST_SECRET = "test-jwt-secret-key-must-be-at-least-32-bytes-long";

	@Test
	void createAndParseAccessToken_returnsSameUserId() {
		JwtTokenProvider provider = new JwtTokenProvider(
			new JwtProperties(TEST_SECRET, Duration.ofMinutes(15), Duration.ofDays(7))
		);

		String token = provider.createAccessToken(42L);

		assertThat(provider.parseUserId(token)).isEqualTo(42L);
	}

	@Test
	void parseTamperedToken_throwsUnauthorized() {
		JwtTokenProvider provider = new JwtTokenProvider(
			new JwtProperties(TEST_SECRET, Duration.ofMinutes(15), Duration.ofDays(7))
		);
		String token = provider.createAccessToken(42L);
		String tampered = token.substring(0, token.length() - 2) + "xx";

		assertThatThrownBy(() -> provider.parseUserId(tampered))
			.isInstanceOf(BusinessException.class)
			.extracting("errorCode")
			.isEqualTo(ErrorCode.UNAUTHORIZED);
	}

	@Test
	void parseExpiredToken_throwsUnauthorized() throws InterruptedException {
		JwtTokenProvider provider = new JwtTokenProvider(
			new JwtProperties(TEST_SECRET, Duration.ofMillis(1), Duration.ofDays(7))
		);
		String token = provider.createAccessToken(42L);
		Thread.sleep(20);

		assertThatThrownBy(() -> provider.parseUserId(token))
			.isInstanceOf(BusinessException.class)
			.extracting("errorCode")
			.isEqualTo(ErrorCode.UNAUTHORIZED);
	}

	@Test
	void generateAndHashRefreshToken_returnsDeterministic64CharHex() {
		JwtTokenProvider provider = new JwtTokenProvider(
			new JwtProperties(TEST_SECRET, Duration.ofMinutes(15), Duration.ofDays(7))
		);

		String raw1 = provider.generateRefreshToken();
		String raw2 = provider.generateRefreshToken();
		String hash1 = provider.hashRefreshToken(raw1);

		assertThat(raw1).isNotEqualTo(raw2);
		assertThat(hash1).hasSize(64);
		assertThat(provider.hashRefreshToken(raw1)).isEqualTo(hash1);
	}
}
