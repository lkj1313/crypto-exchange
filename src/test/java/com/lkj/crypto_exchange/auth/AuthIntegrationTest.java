package com.lkj.crypto_exchange.auth;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.lkj.crypto_exchange.auth.repository.RefreshTokenRepository;
import com.lkj.crypto_exchange.auth.repository.UserRepository;
import com.lkj.crypto_exchange.auth.web.LoginRequest;
import com.lkj.crypto_exchange.auth.web.RefreshRequest;
import com.lkj.crypto_exchange.auth.web.SignupRequest;
import com.lkj.crypto_exchange.auth.web.TokenResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.ObjectMapper;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AuthIntegrationTest {

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private ObjectMapper objectMapper;

	@Autowired
	private UserRepository userRepository;

	@Autowired
	private RefreshTokenRepository refreshTokenRepository;

	@BeforeEach
	void cleanUp() {
		refreshTokenRepository.deleteAllInBatch();
		userRepository.deleteAllInBatch();
	}

	@Test
	void signup_normalizesEmailAndRejectsDuplicate() throws Exception {
		SignupRequest first = new SignupRequest("Trader@Example.com", "password1234");
		mockMvc.perform(post("/api/v1/auth/signup")
				.contentType(MediaType.APPLICATION_JSON)
				.content(objectMapper.writeValueAsString(first)))
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.id").isNumber())
			.andExpect(jsonPath("$.email").value("trader@example.com"))
			.andExpect(jsonPath("$.status").value("ACTIVE"));

		SignupRequest duplicate = new SignupRequest("trader@example.com", "anotherPass12");
		mockMvc.perform(post("/api/v1/auth/signup")
				.contentType(MediaType.APPLICATION_JSON)
				.content(objectMapper.writeValueAsString(duplicate)))
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("DUPLICATE_EMAIL"));
	}

	@Test
	void login_withWrongPassword_returns401InvalidCredentials() throws Exception {
		signup("user@example.com", "password1234");

		LoginRequest wrong = new LoginRequest("user@example.com", "wrong-password");
		mockMvc.perform(post("/api/v1/auth/login")
				.contentType(MediaType.APPLICATION_JSON)
				.content(objectMapper.writeValueAsString(wrong)))
			.andExpect(status().isUnauthorized())
			.andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"));
	}

	@Test
	void me_withoutOrWithInvalidToken_returns401ErrorResponse() throws Exception {
		mockMvc.perform(get("/api/v1/auth/me"))
			.andExpect(status().isUnauthorized())
			.andExpect(jsonPath("$.code").value("UNAUTHORIZED"))
			.andExpect(jsonPath("$.timestamp").exists());

		mockMvc.perform(get("/api/v1/auth/me")
				.header(HttpHeaders.AUTHORIZATION, "Bearer invalid.jwt.token"))
			.andExpect(status().isUnauthorized())
			.andExpect(jsonPath("$.code").value("UNAUTHORIZED"))
			.andExpect(jsonPath("$.message").value("유효하지 않거나 만료된 토큰입니다."));
	}

	@Test
	void signup_login_andMe_returnsAuthenticatedUser() throws Exception {
		signup("alice@example.com", "password1234");
		TokenResponse tokens = login("alice@example.com", "password1234");

		mockMvc.perform(get("/api/v1/auth/me")
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + tokens.accessToken()))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.email").value("alice@example.com"))
			.andExpect(jsonPath("$.status").value("ACTIVE"));
	}

	@Test
	void refresh_rotatesTokenAndReuseRevokesEntireFamily() throws Exception {
		signup("bob@example.com", "password1234");
		TokenResponse firstTokens = login("bob@example.com", "password1234");

		// 1. 정상 재발급 (refresh1 -> refresh2, refresh1 폐기됨)
		MvcResult rotatedResult = mockMvc.perform(post("/api/v1/auth/refresh")
				.contentType(MediaType.APPLICATION_JSON)
				.content(objectMapper.writeValueAsString(new RefreshRequest(firstTokens.refreshToken()))))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.accessToken").isNotEmpty())
			.andExpect(jsonPath("$.refreshToken").isNotEmpty())
			.andReturn();
		TokenResponse secondTokens = objectMapper.readValue(
			rotatedResult.getResponse().getContentAsString(),
			TokenResponse.class
		);

		// 2. 이미 폐기된 refresh1 재사용 (탈취 감지 -> 401 반환 + 패밀리 전체 폐기 커밋)
		mockMvc.perform(post("/api/v1/auth/refresh")
				.contentType(MediaType.APPLICATION_JSON)
				.content(objectMapper.writeValueAsString(new RefreshRequest(firstTokens.refreshToken()))))
			.andExpect(status().isUnauthorized())
			.andExpect(jsonPath("$.code").value("UNAUTHORIZED"));

		// 3. 패밀리 폐기가 롤백되지 않고 실제 커밋되어, 정상 발급됐던 refresh2까지 차단됨
		mockMvc.perform(post("/api/v1/auth/refresh")
				.contentType(MediaType.APPLICATION_JSON)
				.content(objectMapper.writeValueAsString(new RefreshRequest(secondTokens.refreshToken()))))
			.andExpect(status().isUnauthorized())
			.andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
	}

	@Test
	void refresh_withStaleBearerHeaderAttached_stillSucceeds() throws Exception {
		signup("carol@example.com", "password1234");
		TokenResponse tokens = login("carol@example.com", "password1234");

		mockMvc.perform(post("/api/v1/auth/refresh")
				.header(HttpHeaders.AUTHORIZATION, "Bearer expired.or.invalid.token")
				.contentType(MediaType.APPLICATION_JSON)
				.content(objectMapper.writeValueAsString(new RefreshRequest(tokens.refreshToken()))))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.accessToken").isNotEmpty());
	}

	private void signup(String email, String password) throws Exception {
		mockMvc.perform(post("/api/v1/auth/signup")
				.contentType(MediaType.APPLICATION_JSON)
				.content(objectMapper.writeValueAsString(new SignupRequest(email, password))))
			.andExpect(status().isCreated());
	}

	private TokenResponse login(String email, String password) throws Exception {
		MvcResult result = mockMvc.perform(post("/api/v1/auth/login")
				.contentType(MediaType.APPLICATION_JSON)
				.content(objectMapper.writeValueAsString(new LoginRequest(email, password))))
			.andExpect(status().isOk())
			.andReturn();
		return objectMapper.readValue(result.getResponse().getContentAsString(), TokenResponse.class);
	}
}
