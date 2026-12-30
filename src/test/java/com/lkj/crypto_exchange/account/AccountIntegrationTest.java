package com.lkj.crypto_exchange.account;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.lkj.crypto_exchange.account.entity.Account;
import com.lkj.crypto_exchange.account.repository.AccountRepository;
import com.lkj.crypto_exchange.account.repository.LedgerEntryRepository;
import com.lkj.crypto_exchange.account.service.AccountService;
import com.lkj.crypto_exchange.asset.Asset;
import com.lkj.crypto_exchange.auth.repository.RefreshTokenRepository;
import com.lkj.crypto_exchange.auth.repository.UserRepository;
import com.lkj.crypto_exchange.auth.web.LoginRequest;
import com.lkj.crypto_exchange.auth.web.SignupRequest;
import com.lkj.crypto_exchange.auth.web.TokenResponse;
import java.math.BigDecimal;
import org.junit.jupiter.api.AfterEach;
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
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.ObjectMapper;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AccountIntegrationTest {

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private ObjectMapper objectMapper;

	@Autowired
	private AccountService accountService;

	@Autowired
	private AccountRepository accountRepository;

	@Autowired
	private LedgerEntryRepository ledgerEntryRepository;

	@Autowired
	private RefreshTokenRepository refreshTokenRepository;

	@Autowired
	private UserRepository userRepository;

	// 계좌가 남아 있으면 다른 테스트가 users를 지울 때 FK 오류가 나므로 끝난 뒤에도 비운다.
	@BeforeEach
	@AfterEach
	void cleanUp() {
		ledgerEntryRepository.deleteAllInBatch();
		accountRepository.deleteAllInBatch();
		refreshTokenRepository.deleteAllInBatch();
		userRepository.deleteAllInBatch();
	}

	@Test
	void deposit_returnsBalanceAndSavesAccountAndLedger() throws Exception {
		String token = signupAndLogin("alice@example.com");

		deposit(token, """
			{"asset": "USDT", "amount": 1000}""")
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.asset").value("USDT"))
			.andExpect(jsonPath("$.available").value("1000.00000000"))
			.andExpect(jsonPath("$.locked").value("0.00000000"));

		assertThat(accountRepository.findAll()).singleElement().satisfies(account -> {
			assertThat(account.getUserId()).isEqualTo(userId("alice@example.com"));
			assertThat(account.getAsset()).isEqualTo(Asset.USDT);
			assertThat(account.getAvailable()).isEqualByComparingTo("1000");
		});
		assertThat(ledgerEntryRepository.findAll()).singleElement()
			.satisfies(entry -> assertThat(entry.getDeltaAvailable()).isEqualByComparingTo("1000"));
	}

	@Test
	void deposit_withoutToken_returns401AndSavesNothing() throws Exception {
		mockMvc.perform(post("/api/v1/accounts/deposits")
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
					{"asset": "USDT", "amount": 1000}"""))
			.andExpect(status().isUnauthorized())
			.andExpect(jsonPath("$.code").value("UNAUTHORIZED"));

		assertNothingSaved();
	}

	@Test
	void deposit_unsupportedAsset_returns400AndSavesNothing() throws Exception {
		String token = signupAndLogin("alice@example.com");

		deposit(token, """
			{"asset": "ABC", "amount": 1000}""")
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("INVALID_JSON"));

		assertNothingSaved();
	}

	@Test
	void deposit_missingFields_returns400WithFieldErrors() throws Exception {
		String token = signupAndLogin("alice@example.com");

		deposit(token, """
			{"amount": 1000}""")
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("INVALID_INPUT"))
			.andExpect(jsonPath("$.fieldErrors[0].field").value("asset"));
		deposit(token, """
			{"asset": "USDT"}""")
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("INVALID_INPUT"))
			.andExpect(jsonPath("$.fieldErrors[0].field").value("amount"));

		assertNothingSaved();
	}

	@Test
	void deposit_invalidAmount_returns400AndSavesNothing() throws Exception {
		String token = signupAndLogin("alice@example.com");

		for (String amount : new String[] {"0", "-5", "1000000.00000001", "0.000000001"}) {
			deposit(token, "{\"asset\": \"USDT\", \"amount\": " + amount + "}")
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_INPUT"));
		}

		assertNothingSaved();
	}

	@Test
	void deposit_byTwoUsers_keepsBalancesSeparate() throws Exception {
		String aliceToken = signupAndLogin("alice@example.com");
		String bobToken = signupAndLogin("bob@example.com");

		deposit(aliceToken, """
			{"asset": "USDT", "amount": 1000}""")
			.andExpect(status().isOk());
		deposit(bobToken, """
			{"asset": "USDT", "amount": 30}""")
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.available").value("30.00000000"));

		assertThat(usdtAccount("alice@example.com").getAvailable()).isEqualByComparingTo("1000");
		assertThat(usdtAccount("bob@example.com").getAvailable()).isEqualByComparingTo("30");
	}

	@Test
	void getBalances_withoutAnyAccount_returnsZerosAndCreatesNoAccount() throws Exception {
		String token = signupAndLogin("alice@example.com");

		getBalances(token)
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.length()").value(2))
			.andExpect(jsonPath("$[0].asset").value("USDT"))
			.andExpect(jsonPath("$[0].available").value("0.00000000"))
			.andExpect(jsonPath("$[0].locked").value("0.00000000"))
			.andExpect(jsonPath("$[1].asset").value("BTC"))
			.andExpect(jsonPath("$[1].available").value("0.00000000"))
			.andExpect(jsonPath("$[1].locked").value("0.00000000"));

		assertNothingSaved();
	}

	@Test
	void getBalances_showsAvailableAndLockedOfOwnAccountsOnly() throws Exception {
		String aliceToken = signupAndLogin("alice@example.com");
		signupAndLogin("bob@example.com");
		accountService.deposit(userId("alice@example.com"), Asset.USDT, new BigDecimal("1000"));
		accountService.lock(userId("alice@example.com"), Asset.USDT, new BigDecimal("300"), 1L);
		accountService.deposit(userId("bob@example.com"), Asset.BTC, new BigDecimal("5"));

		getBalances(aliceToken)
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.length()").value(2))
			.andExpect(jsonPath("$[0].asset").value("USDT"))
			.andExpect(jsonPath("$[0].available").value("700.00000000"))
			.andExpect(jsonPath("$[0].locked").value("300.00000000"))
			.andExpect(jsonPath("$[1].asset").value("BTC"))
			.andExpect(jsonPath("$[1].available").value("0.00000000"));
	}

	@Test
	void getBalances_withoutToken_returns401() throws Exception {
		mockMvc.perform(get("/api/v1/accounts"))
			.andExpect(status().isUnauthorized())
			.andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
	}

	private ResultActions getBalances(String token) throws Exception {
		return mockMvc.perform(get("/api/v1/accounts")
			.header(HttpHeaders.AUTHORIZATION, "Bearer " + token));
	}

	private ResultActions deposit(String token, String body) throws Exception {
		return mockMvc.perform(post("/api/v1/accounts/deposits")
			.header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
			.contentType(MediaType.APPLICATION_JSON)
			.content(body));
	}

	private void assertNothingSaved() {
		assertThat(accountRepository.count()).isZero();
		assertThat(ledgerEntryRepository.count()).isZero();
	}

	private Account usdtAccount(String email) {
		return accountRepository.findByUserIdAndAsset(userId(email), Asset.USDT).orElseThrow();
	}

	private Long userId(String email) {
		return userRepository.findByEmail(email).orElseThrow().getId();
	}

	private String signupAndLogin(String email) throws Exception {
		mockMvc.perform(post("/api/v1/auth/signup")
				.contentType(MediaType.APPLICATION_JSON)
				.content(objectMapper.writeValueAsString(new SignupRequest(email, "password1234"))))
			.andExpect(status().isCreated());
		MvcResult result = mockMvc.perform(post("/api/v1/auth/login")
				.contentType(MediaType.APPLICATION_JSON)
				.content(objectMapper.writeValueAsString(new LoginRequest(email, "password1234"))))
			.andExpect(status().isOk())
			.andReturn();
		return objectMapper.readValue(result.getResponse().getContentAsString(), TokenResponse.class).accessToken();
	}
}
