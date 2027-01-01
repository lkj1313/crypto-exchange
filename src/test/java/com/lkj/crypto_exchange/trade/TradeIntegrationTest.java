package com.lkj.crypto_exchange.trade;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.lkj.crypto_exchange.account.repository.AccountRepository;
import com.lkj.crypto_exchange.account.repository.LedgerEntryRepository;
import com.lkj.crypto_exchange.account.service.AccountService;
import com.lkj.crypto_exchange.asset.Asset;
import com.lkj.crypto_exchange.auth.repository.RefreshTokenRepository;
import com.lkj.crypto_exchange.auth.repository.UserRepository;
import com.lkj.crypto_exchange.auth.web.LoginRequest;
import com.lkj.crypto_exchange.auth.web.SignupRequest;
import com.lkj.crypto_exchange.auth.web.TokenResponse;
import com.lkj.crypto_exchange.market.Market;
import com.lkj.crypto_exchange.order.entity.OrderSide;
import com.lkj.crypto_exchange.order.repository.OrderRepository;
import com.lkj.crypto_exchange.order.service.OrderService;
import com.lkj.crypto_exchange.trade.repository.TradeRepository;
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
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class TradeIntegrationTest {

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private ObjectMapper objectMapper;

	@Autowired
	private OrderService orderService;

	@Autowired
	private AccountService accountService;

	@Autowired
	private TradeRepository tradeRepository;

	@Autowired
	private OrderRepository orderRepository;

	@Autowired
	private LedgerEntryRepository ledgerEntryRepository;

	@Autowired
	private AccountRepository accountRepository;

	@Autowired
	private RefreshTokenRepository refreshTokenRepository;

	@Autowired
	private UserRepository userRepository;

	// 체결·주문이 남아 있으면 다른 테스트가 users를 지울 때 FK 오류가 나므로 끝난 뒤에도 비운다.
	@BeforeEach
	@AfterEach
	void cleanUp() {
		tradeRepository.deleteAllInBatch();
		orderRepository.deleteAllInBatch();
		ledgerEntryRepository.deleteAllInBatch();
		accountRepository.deleteAllInBatch();
		refreshTokenRepository.deleteAllInBatch();
		userRepository.deleteAllInBatch();
	}

	@Test
	void getTrades_returnsActualPriceWithoutCounterpartyInfo() throws Exception {
		String aliceToken = signupAndDeposit("alice@example.com", Asset.USDT, "102");
		signupAndDeposit("bob@example.com", Asset.BTC, "0.4");
		place("bob@example.com", OrderSide.SELL, "100", "0.4");
		Long aliceOrderId = place("alice@example.com", OrderSide.BUY, "102", "1");

		MvcResult result = getTrades(aliceToken, aliceOrderId, null)
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.trades.length()").value(1))
			.andExpect(jsonPath("$.trades[0].tradeId").isNumber())
			.andExpect(jsonPath("$.trades[0].price").value("100.00000000"))
			.andExpect(jsonPath("$.trades[0].quantity").value("0.40000000"))
			.andExpect(jsonPath("$.trades[0].createdAt").isNotEmpty())
			.andExpect(jsonPath("$.nextCursor").isEmpty())
			.andReturn();

		assertThat(readBody(result).get("trades").get(0).propertyNames())
			.containsExactlyInAnyOrder("tradeId", "price", "quantity", "createdAt");
	}

	@Test
	void getTrades_withNextCursor_returnsFollowingPage() throws Exception {
		String aliceToken = signupAndDeposit("alice@example.com", Asset.BTC, "21");
		signupAndDeposit("bob@example.com", Asset.USDT, "21");
		Long aliceOrderId = place("alice@example.com", OrderSide.SELL, "1", "21");
		for (int i = 0; i < 21; i++) {
			place("bob@example.com", OrderSide.BUY, "1", "1");
		}

		MvcResult first = getTrades(aliceToken, aliceOrderId, null)
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.trades.length()").value(20))
			.andExpect(jsonPath("$.nextCursor").isNumber())
			.andReturn();

		getTrades(aliceToken, aliceOrderId, readBody(first).get("nextCursor").toString())
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.trades.length()").value(1))
			.andExpect(jsonPath("$.nextCursor").isEmpty());
	}

	@Test
	void getTrades_otherUsersOrder_returns404() throws Exception {
		signupAndDeposit("alice@example.com", Asset.USDT, "100");
		String bobToken = signupAndDeposit("bob@example.com", Asset.BTC, "1");
		Long aliceOrderId = place("alice@example.com", OrderSide.BUY, "100", "1");
		place("bob@example.com", OrderSide.SELL, "100", "1");

		getTrades(bobToken, aliceOrderId, null)
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("ORDER_NOT_FOUND"));
	}

	@Test
	void getTrades_nonNumericOrderIdOrCursor_returns400() throws Exception {
		String token = signupAndDeposit("alice@example.com", Asset.USDT, "100");

		getTrades(token, "abc", null)
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.fieldErrors[0].field").value("orderId"));
		getTrades(token, 1, "abc")
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.fieldErrors[0].field").value("cursor"));
	}

	@Test
	void getRecentTrades_showsOthersTradesWithoutTheirInfo() throws Exception {
		signupAndDeposit("alice@example.com", Asset.USDT, "102");
		signupAndDeposit("bob@example.com", Asset.BTC, "1");
		String carolToken = signupAndDeposit("carol@example.com", Asset.USDT, "1");
		place("bob@example.com", OrderSide.SELL, "100", "0.4");
		place("alice@example.com", OrderSide.BUY, "102", "1");

		MvcResult result = getRecentTrades(carolToken, "BTC_USDT")
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.length()").value(1))
			.andExpect(jsonPath("$[0].price").value("100.00000000"))
			.andExpect(jsonPath("$[0].quantity").value("0.40000000"))
			.andReturn();

		assertThat(readBody(result).get(0).propertyNames())
			.containsExactlyInAnyOrder("tradeId", "price", "quantity", "createdAt");
	}

	@Test
	void getRecentTrades_unknownMarket_returns400() throws Exception {
		String token = signupAndDeposit("alice@example.com", Asset.USDT, "100");

		getRecentTrades(token, "ETH_USDT")
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.fieldErrors[0].field").value("market"));
	}

	@Test
	void withoutToken_returns401() throws Exception {
		mockMvc.perform(get("/api/v1/orders/1/trades"))
			.andExpect(status().isUnauthorized());
		mockMvc.perform(get("/api/v1/markets/BTC_USDT/trades"))
			.andExpect(status().isUnauthorized());
	}

	private ResultActions getTrades(String token, Object orderId, String cursor) throws Exception {
		MockHttpServletRequestBuilder request = get("/api/v1/orders/{orderId}/trades", orderId)
			.header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
		if (cursor != null) {
			request.param("cursor", cursor);
		}
		return mockMvc.perform(request);
	}

	private ResultActions getRecentTrades(String token, String market) throws Exception {
		return mockMvc.perform(get("/api/v1/markets/{market}/trades", market)
			.header(HttpHeaders.AUTHORIZATION, "Bearer " + token));
	}

	private JsonNode readBody(MvcResult result) throws Exception {
		return objectMapper.readTree(result.getResponse().getContentAsString());
	}

	private Long place(String email, OrderSide side, String price, String quantity) {
		return orderService.place(
			userId(email), Market.BTC_USDT, side, new BigDecimal(price), new BigDecimal(quantity)).orderId();
	}

	private Long userId(String email) {
		return userRepository.findByEmail(email).orElseThrow().getId();
	}

	private String signupAndDeposit(String email, Asset asset, String amount) throws Exception {
		mockMvc.perform(post("/api/v1/auth/signup")
				.contentType(MediaType.APPLICATION_JSON)
				.content(objectMapper.writeValueAsString(new SignupRequest(email, "password1234"))))
			.andExpect(status().isCreated());
		accountService.deposit(userId(email), asset, new BigDecimal(amount));
		MvcResult result = mockMvc.perform(post("/api/v1/auth/login")
				.contentType(MediaType.APPLICATION_JSON)
				.content(objectMapper.writeValueAsString(new LoginRequest(email, "password1234"))))
			.andExpect(status().isOk())
			.andReturn();
		return objectMapper.readValue(result.getResponse().getContentAsString(), TokenResponse.class).accessToken();
	}
}
