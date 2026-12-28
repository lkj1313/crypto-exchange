package com.lkj.crypto_exchange.auth.service;

import com.lkj.crypto_exchange.auth.entity.RefreshToken;
import com.lkj.crypto_exchange.auth.entity.User;
import com.lkj.crypto_exchange.auth.entity.UserStatus;
import com.lkj.crypto_exchange.auth.repository.RefreshTokenRepository;
import com.lkj.crypto_exchange.auth.repository.UserRepository;
import com.lkj.crypto_exchange.auth.security.JwtTokenProvider;
import com.lkj.crypto_exchange.common.error.BusinessException;
import com.lkj.crypto_exchange.common.error.ErrorCode;
import java.time.Instant;
import java.util.Locale;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class AuthService {

	private final UserRepository userRepository;
	private final RefreshTokenRepository refreshTokenRepository;
	private final PasswordEncoder passwordEncoder;
	private final JwtTokenProvider jwtTokenProvider;

	@Transactional
	public UserResult signup(String email, String rawPassword) {
		String normalizedEmail = normalizeEmail(email);
		if (userRepository.existsByEmail(normalizedEmail)) {
			throw new BusinessException(ErrorCode.DUPLICATE_EMAIL);
		}

		User user = User.create(normalizedEmail, passwordEncoder.encode(rawPassword));
		try {
			User saved = userRepository.saveAndFlush(user);
			return UserResult.from(saved);
		} catch (DataIntegrityViolationException e) {
			throw new BusinessException(ErrorCode.DUPLICATE_EMAIL);
		}
	}

	@Transactional
	public TokenResult login(String email, String rawPassword) {
		String normalizedEmail = normalizeEmail(email);
		User user = userRepository.findByEmail(normalizedEmail)
			.orElseThrow(() -> new BusinessException(ErrorCode.INVALID_CREDENTIALS));

		if (!passwordEncoder.matches(rawPassword, user.getPasswordHash())) {
			throw new BusinessException(ErrorCode.INVALID_CREDENTIALS);
		}
		if (!user.isActive()) {
			throw new BusinessException(ErrorCode.ACCOUNT_SUSPENDED);
		}

		String familyId = UUID.randomUUID().toString();
		return issueTokenPair(user.getId(), familyId);
	}

	@Transactional(noRollbackFor = RefreshTokenReuseException.class)
	public TokenResult refresh(String rawRefreshToken) {
		String tokenHash = jwtTokenProvider.hashRefreshToken(rawRefreshToken);
		RefreshToken storedToken = refreshTokenRepository.findByTokenHashForUpdate(tokenHash)
			.orElseThrow(() -> new BusinessException(ErrorCode.UNAUTHORIZED, "유효하지 않은 리프레시 토큰입니다."));

		if (storedToken.isRevoked()) {
			refreshTokenRepository.revokeAllByUserIdAndFamilyId(storedToken.getUserId(), storedToken.getFamilyId());
			throw new RefreshTokenReuseException();
		}

		if (storedToken.isExpired(Instant.now())) {
			throw new BusinessException(ErrorCode.UNAUTHORIZED, "만료된 리프레시 토큰입니다.");
		}

		User user = userRepository.findById(storedToken.getUserId())
			.orElseThrow(() -> new BusinessException(ErrorCode.UNAUTHORIZED, "유효하지 않은 사용자입니다."));
		if (!user.isActive()) {
			throw new BusinessException(ErrorCode.ACCOUNT_SUSPENDED);
		}

		storedToken.revoke();
		return issueTokenPair(user.getId(), storedToken.getFamilyId());
	}

	@Transactional(readOnly = true)
	public UserResult getMe(Long userId) {
		User user = userRepository.findById(userId)
			.orElseThrow(() -> new BusinessException(ErrorCode.USER_NOT_FOUND));
		return UserResult.from(user);
	}

	private TokenResult issueTokenPair(Long userId, String familyId) {
		String accessToken = jwtTokenProvider.createAccessToken(userId);
		String rawRefreshToken = jwtTokenProvider.generateRefreshToken();
		String refreshTokenHash = jwtTokenProvider.hashRefreshToken(rawRefreshToken);
		Instant refreshExpiresAt = Instant.now().plus(jwtTokenProvider.refreshTokenExpiration());

		refreshTokenRepository.save(RefreshToken.issue(userId, familyId, refreshTokenHash, refreshExpiresAt));

		return new TokenResult(
			"Bearer",
			accessToken,
			rawRefreshToken,
			jwtTokenProvider.accessTokenExpirationSeconds()
		);
	}

	private String normalizeEmail(String email) {
		return email.trim().toLowerCase(Locale.ROOT);
	}

	public record UserResult(Long id, String email, UserStatus status, Instant createdAt) {

		static UserResult from(User user) {
			return new UserResult(user.getId(), user.getEmail(), user.getStatus(), user.getCreatedAt());
		}
	}

	public record TokenResult(String tokenType, String accessToken, String refreshToken, long expiresIn) {
	}
}
