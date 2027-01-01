package com.lkj.crypto_exchange.order;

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
import com.lkj.crypto_exchange.order.repository.OrderRepository;
import com.lkj.crypto_exchange.trade.repository.TradeRepository;
import java.math.BigDecimal;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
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
import tools.jackson.databind.ObjectMapper;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class OrderIntegrationTest {

	private static final String BUY_ONE_AT_100 = """
		{"market": "BTC_USDT", "side": "BUY", "price": 100, "quantity": 1}""";

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private ObjectMapper objectMapper;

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

	// 주문·계좌가 남아 있으면 다른 테스트가 users를 지울 때 FK 오류가 나므로 끝난 뒤에도 비운다.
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
	void place_returns201WithOrderAndLocksMoney() throws Exception {
		String token = signupAndDeposit("alice@example.com", "150");

		place(token, BUY_ONE_AT_100)
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.orderId").isNumber())
			.andExpect(jsonPath("$.market").value("BTC_USDT"))
			.andExpect(jsonPath("$.side").value("BUY"))
			.andExpect(jsonPath("$.price").value("100.00000000"))
			.andExpect(jsonPath("$.quantity").value("1.00000000"))
			.andExpect(jsonPath("$.remainingQuantity").value("1.00000000"))
			.andExpect(jsonPath("$.status").value("OPEN"))
			.andExpect(jsonPath("$.createdAt").isNotEmpty());

		assertThat(orderRepository.findAll()).singleElement()
			.satisfies(order -> assertThat(order.getUserId()).isEqualTo(userId("alice@example.com")));
		assertUsdt("alice@example.com", "50", "100");
	}

	@Test
	void place_withMatchingCounterOrder_returnsFilledOrder() throws Exception {
		String aliceToken = signupAndDeposit("alice@example.com", "150");
		String bobToken = signupAndDeposit("bob@example.com", "1");
		accountService.deposit(userId("bob@example.com"), Asset.BTC, BigDecimal.ONE);
		placeAndGetId(aliceToken);

		place(bobToken, """
			{"market": "BTC_USDT", "side": "SELL", "price": 100, "quantity": 1}""")
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.status").value("FILLED"))
			.andExpect(jsonPath("$.remainingQuantity").value("0.00000000"));

		assertUsdt("alice@example.com", "50", "0");
		assertUsdt("bob@example.com", "101", "0");
	}

	@Test
	void place_insufficientBalance_returns400AndSavesNoOrder() throws Exception {
		String token = signupAndDeposit("alice@example.com", "99.99");

		place(token, BUY_ONE_AT_100)
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("INSUFFICIENT_BALANCE"));

		assertNoOrderAndNothingLocked("99.99");
	}

	@Test
	void place_emptyBody_reportsEveryRequiredField() throws Exception {
		String token = signupAndDeposit("alice@example.com", "150");

		place(token, "{}")
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("INVALID_INPUT"))
			.andExpect(jsonPath("$.fieldErrors.length()").value(4));

		assertNoOrderAndNothingLocked("150");
	}

	@ParameterizedTest
	@CsvSource({
		"0, 1", "-1, 1", "100.123, 1", "1000000.01, 0.0001",
		"100, 0", "100, -1", "100, 0.0000001", "0.01, 1000000.000001"
	})
	void place_invalidPriceOrQuantity_returns400(String price, String quantity) throws Exception {
		String token = signupAndDeposit("alice@example.com", "1000000");

		place(token, """
			{"market": "BTC_USDT", "side": "BUY", "price": %s, "quantity": %s}""".formatted(price, quantity))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("INVALID_INPUT"));

		assertNoOrderAndNothingLocked("1000000");
	}

	@ParameterizedTest
	@ValueSource(strings = {
		"{\"market\": \"ETH_USDT\", \"side\": \"BUY\", \"price\": 100, \"quantity\": 1}",
		"{\"market\": \"BTC_USDT\", \"side\": \"HOLD\", \"price\": 100, \"quantity\": 1}",
		"{\"market\": \"BTC_USDT\", \"side\": 0, \"price\": 100, \"quantity\": 1}",
		"{\"market\": \"BTC_USDT\", \"side\": \"0\", \"price\": 100, \"quantity\": 1}"
	})
	void place_unknownMarketOrSide_returns400(String body) throws Exception {
		String token = signupAndDeposit("alice@example.com", "150");

		place(token, body)
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("INVALID_JSON"));

		assertNoOrderAndNothingLocked("150");
	}

	@Test
	void cancel_returnsCanceledOrderAndMoney() throws Exception {
		String token = signupAndDeposit("alice@example.com", "150");
		long orderId = placeAndGetId(token);

		cancel(token, orderId)
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.orderId").value(orderId))
			.andExpect(jsonPath("$.status").value("CANCELED"));

		assertUsdt("alice@example.com", "150", "0");
	}

	@Test
	void cancel_twice_returns409() throws Exception {
		String token = signupAndDeposit("alice@example.com", "150");
		long orderId = placeAndGetId(token);
		cancel(token, orderId).andExpect(status().isOk());

		cancel(token, orderId)
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("ORDER_NOT_OPEN"));

		assertUsdt("alice@example.com", "150", "0");
	}

	@Test
	void cancel_otherUsersOrder_returns404AndKeepsOrder() throws Exception {
		String aliceToken = signupAndDeposit("alice@example.com", "150");
		String bobToken = signupAndDeposit("bob@example.com", "150");
		long aliceOrderId = placeAndGetId(aliceToken);

		cancel(bobToken, aliceOrderId)
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("ORDER_NOT_FOUND"));

		assertUsdt("alice@example.com", "50", "100");
	}

	@Test
	void cancel_nonNumericOrderId_returns400() throws Exception {
		String token = signupAndDeposit("alice@example.com", "150");

		cancel(token, "abc")
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.fieldErrors[0].field").value("orderId"));
	}

	@Test
	void getOrders_returnsMyOrdersNewestFirst() throws Exception {
		String aliceToken = signupAndDeposit("alice@example.com", "250");
		String bobToken = signupAndDeposit("bob@example.com", "100");
		long firstId = placeAndGetId(aliceToken);
		placeAndGetId(bobToken);
		long secondId = placeAndGetId(aliceToken);
		cancel(aliceToken, firstId).andExpect(status().isOk());

		getOrders(aliceToken, null)
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.orders.length()").value(2))
			.andExpect(jsonPath("$.orders[0].orderId").value(secondId))
			.andExpect(jsonPath("$.orders[0].market").value("BTC_USDT"))
			.andExpect(jsonPath("$.orders[0].side").value("BUY"))
			.andExpect(jsonPath("$.orders[0].price").value("100.00000000"))
			.andExpect(jsonPath("$.orders[0].quantity").value("1.00000000"))
			.andExpect(jsonPath("$.orders[0].remainingQuantity").value("1.00000000"))
			.andExpect(jsonPath("$.orders[0].status").value("OPEN"))
			.andExpect(jsonPath("$.orders[0].createdAt").isNotEmpty())
			.andExpect(jsonPath("$.orders[1].orderId").value(firstId))
			.andExpect(jsonPath("$.orders[1].status").value("CANCELED"))
			.andExpect(jsonPath("$.nextCursor").isEmpty());
	}

	@Test
	void getOrders_withNextCursor_returnsFollowingPage() throws Exception {
		String token = signupAndDeposit("alice@example.com", "2100");
		long oldestId = placeAndGetId(token);
		for (int i = 0; i < 20; i++) {
			placeAndGetId(token);
		}

		MvcResult first = getOrders(token, null)
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.orders.length()").value(20))
			.andExpect(jsonPath("$.nextCursor").isNumber())
			.andReturn();
		String nextCursor = objectMapper.readTree(first.getResponse().getContentAsString()).get("nextCursor").toString();

		getOrders(token, nextCursor)
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.orders.length()").value(1))
			.andExpect(jsonPath("$.orders[0].orderId").value(oldestId))
			.andExpect(jsonPath("$.nextCursor").isEmpty());
	}

	@Test
	void getOrders_nonNumericCursor_returns400() throws Exception {
		String token = signupAndDeposit("alice@example.com", "150");

		getOrders(token, "abc")
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.fieldErrors[0].field").value("cursor"));
	}

	@Test
	void getOrderBook_returnsPricesAndQuantitiesOnly() throws Exception {
		String aliceToken = signupAndDeposit("alice@example.com", "250");
		String bobToken = signupAndDeposit("bob@example.com", "100");
		placeAndGetId(aliceToken);
		placeAndGetId(aliceToken);

		MvcResult result = getOrderBook(bobToken, "BTC_USDT")
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.sells").isEmpty())
			.andExpect(jsonPath("$.buys.length()").value(1))
			.andExpect(jsonPath("$.buys[0].price").value("100.00000000"))
			.andExpect(jsonPath("$.buys[0].quantity").value("2.00000000"))
			.andReturn();

		assertThat(objectMapper.readTree(result.getResponse().getContentAsString()).get("buys").get(0).propertyNames())
			.containsExactlyInAnyOrder("price", "quantity");
	}

	@Test
	void getOrderBook_unknownMarket_returns400() throws Exception {
		String token = signupAndDeposit("alice@example.com", "150");

		getOrderBook(token, "ETH_USDT")
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.fieldErrors[0].field").value("market"));
	}

	@Test
	void withoutToken_returns401() throws Exception {
		mockMvc.perform(post("/api/v1/orders").contentType(MediaType.APPLICATION_JSON).content(BUY_ONE_AT_100))
			.andExpect(status().isUnauthorized());
		mockMvc.perform(post("/api/v1/orders/1/cancel"))
			.andExpect(status().isUnauthorized());
		mockMvc.perform(get("/api/v1/orders"))
			.andExpect(status().isUnauthorized());
		mockMvc.perform(get("/api/v1/markets/BTC_USDT/order-book"))
			.andExpect(status().isUnauthorized());

		assertThat(orderRepository.count()).isZero();
	}

	private ResultActions place(String token, String body) throws Exception {
		return mockMvc.perform(post("/api/v1/orders")
			.header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
			.contentType(MediaType.APPLICATION_JSON)
			.content(body));
	}

	private long placeAndGetId(String token) throws Exception {
		MvcResult result = place(token, BUY_ONE_AT_100).andExpect(status().isCreated()).andReturn();
		return objectMapper.readTree(result.getResponse().getContentAsString()).get("orderId").asLong();
	}

	private ResultActions cancel(String token, Object orderId) throws Exception {
		return mockMvc.perform(post("/api/v1/orders/{orderId}/cancel", orderId)
			.header(HttpHeaders.AUTHORIZATION, "Bearer " + token));
	}

	private ResultActions getOrders(String token, String cursor) throws Exception {
		MockHttpServletRequestBuilder request = get("/api/v1/orders")
			.header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
		if (cursor != null) {
			request.param("cursor", cursor);
		}
		return mockMvc.perform(request);
	}

	private ResultActions getOrderBook(String token, String market) throws Exception {
		return mockMvc.perform(get("/api/v1/markets/{market}/order-book", market)
			.header(HttpHeaders.AUTHORIZATION, "Bearer " + token));
	}

	private void assertNoOrderAndNothingLocked(String available) {
		assertThat(orderRepository.count()).isZero();
		assertUsdt("alice@example.com", available, "0");
	}

	private void assertUsdt(String email, String available, String locked) {
		Account account = accountRepository.findByUserIdAndAsset(userId(email), Asset.USDT).orElseThrow();
		assertThat(account.getAvailable()).isEqualByComparingTo(available);
		assertThat(account.getLocked()).isEqualByComparingTo(locked);
	}

	private Long userId(String email) {
		return userRepository.findByEmail(email).orElseThrow().getId();
	}

	private String signupAndDeposit(String email, String usdt) throws Exception {
		mockMvc.perform(post("/api/v1/auth/signup")
				.contentType(MediaType.APPLICATION_JSON)
				.content(objectMapper.writeValueAsString(new SignupRequest(email, "password1234"))))
			.andExpect(status().isCreated());
		accountService.deposit(userId(email), Asset.USDT, new BigDecimal(usdt));
		MvcResult result = mockMvc.perform(post("/api/v1/auth/login")
				.contentType(MediaType.APPLICATION_JSON)
				.content(objectMapper.writeValueAsString(new LoginRequest(email, "password1234"))))
			.andExpect(status().isOk())
			.andReturn();
		return objectMapper.readValue(result.getResponse().getContentAsString(), TokenResponse.class).accessToken();
	}
}
