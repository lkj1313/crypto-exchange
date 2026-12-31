package com.lkj.crypto_exchange.order;

import static org.assertj.core.api.Assertions.assertThat;

import com.lkj.crypto_exchange.auth.entity.User;
import com.lkj.crypto_exchange.auth.repository.RefreshTokenRepository;
import com.lkj.crypto_exchange.auth.repository.UserRepository;
import com.lkj.crypto_exchange.market.Market;
import com.lkj.crypto_exchange.order.entity.Order;
import com.lkj.crypto_exchange.order.entity.OrderSide;
import com.lkj.crypto_exchange.order.repository.OrderRepository;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.support.TransactionTemplate;

@SpringBootTest
@ActiveProfiles("test")
class OrderMatchingQueryTest {

	@Autowired
	private OrderRepository orderRepository;

	@Autowired
	private RefreshTokenRepository refreshTokenRepository;

	@Autowired
	private UserRepository userRepository;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Autowired
	private TransactionTemplate transactionTemplate;

	private Long me;

	@BeforeEach
	void setUp() {
		cleanUp();
		me = createUser("me");
	}

	// 주문이 남아 있으면 다른 테스트가 users를 지울 때 FK 오류가 나므로 끝난 뒤에도 비운다.
	@AfterEach
	void cleanUp() {
		orderRepository.deleteAllInBatch();
		refreshTokenRepository.deleteAllInBatch();
		userRepository.deleteAllInBatch();
	}

	@Test
	void findBestSell_picksCheapestThenEarliestWithinMyPrice() {
		saveOrder("erin", OrderSide.SELL, "103");
		Long bob = saveOrder("bob", OrderSide.SELL, "101");
		Long dave = saveOrder("dave", OrderSide.SELL, "101");
		Long carol = saveOrder("carol", OrderSide.SELL, "100");

		assertThat(findBestSell("102")).contains(carol);
		changeStatus(carol, "FILLED");
		assertThat(findBestSell("102")).contains(bob);
		changeStatus(bob, "FILLED");
		assertThat(findBestSell("102")).contains(dave);
		changeStatus(dave, "FILLED");
		assertThat(findBestSell("102")).isEmpty();
	}

	@Test
	void findBestBuy_picksMostExpensiveThenEarliestWithinMyPrice() {
		saveOrder("erin", OrderSide.BUY, "98");
		Long bob = saveOrder("bob", OrderSide.BUY, "100");
		Long dave = saveOrder("dave", OrderSide.BUY, "100");
		Long carol = saveOrder("carol", OrderSide.BUY, "101");

		assertThat(findBestBuy("99")).contains(carol);
		changeStatus(carol, "FILLED");
		assertThat(findBestBuy("99")).contains(bob);
		changeStatus(bob, "FILLED");
		assertThat(findBestBuy("99")).contains(dave);
		changeStatus(dave, "FILLED");
		assertThat(findBestBuy("99")).isEmpty();
	}

	@Test
	void findBest_samePriceMatches() {
		Long sell = saveOrder("bob", OrderSide.SELL, "100");
		Long buy = saveOrder("carol", OrderSide.BUY, "90");

		assertThat(findBestSell("100")).contains(sell);
		assertThat(findBestSell("99.99")).isEmpty();
		assertThat(findBestBuy("90")).contains(buy);
		assertThat(findBestBuy("90.01")).isEmpty();
	}

	@Test
	void findBest_skipsMyOwnAndFinishedOrders() {
		saveOrder(me, OrderSide.SELL, "100");
		saveOrder(me, OrderSide.BUY, "100");
		changeStatus(saveOrder("bob", OrderSide.SELL, "100"), "CANCELED");
		changeStatus(saveOrder("carol", OrderSide.BUY, "100"), "FILLED");

		assertThat(findBestSell("100")).isEmpty();
		assertThat(findBestBuy("100")).isEmpty();
	}

	@Test
	void findBest_locksOnlyPickedOrder() {
		Long sellSecond = saveOrder("bob", OrderSide.SELL, "101");
		saveOrder("carol", OrderSide.SELL, "100");
		Long buySecond = saveOrder("dave", OrderSide.BUY, "98");
		saveOrder("erin", OrderSide.BUY, "99");

		transactionTemplate.executeWithoutResult(status -> {
			findBestSell("102");
			findBestBuy("97");
			assertThat(findUnlockedOrderIdsFromAnotherConnection()).containsExactlyInAnyOrder(sellSecond, buySecond);
		});
	}

	private Optional<Long> findBestSell(String price) {
		return transactionTemplate.execute(status -> orderRepository
			.findBestSellOrderForUpdate(Market.BTC_USDT, new BigDecimal(price), me).map(Order::getId));
	}

	private Optional<Long> findBestBuy(String price) {
		return transactionTemplate.execute(status -> orderRepository
			.findBestBuyOrderForUpdate(Market.BTC_USDT, new BigDecimal(price), me).map(Order::getId));
	}

	private List<Long> findUnlockedOrderIdsFromAnotherConnection() {
		return CompletableFuture
			.supplyAsync(() -> jdbcTemplate.queryForList("SELECT id FROM orders FOR UPDATE SKIP LOCKED", Long.class))
			.orTimeout(10, TimeUnit.SECONDS)
			.join();
	}

	private Long createUser(String name) {
		return userRepository.save(User.create(name + "@example.com", "hash")).getId();
	}

	private Long saveOrder(String name, OrderSide side, String price) {
		return saveOrder(createUser(name), side, price);
	}

	private Long saveOrder(Long userId, OrderSide side, String price) {
		return orderRepository.save(Order.place(
			userId, Market.BTC_USDT, side, new BigDecimal(price), BigDecimal.ONE)).getId();
	}

	private void changeStatus(Long orderId, String status) {
		jdbcTemplate.update("UPDATE orders SET status = ? WHERE id = ?", status, orderId);
	}
}
