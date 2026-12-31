package com.lkj.crypto_exchange.trade;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.assertj.core.api.Assertions.tuple;

import com.lkj.crypto_exchange.account.entity.Account;
import com.lkj.crypto_exchange.account.repository.AccountRepository;
import com.lkj.crypto_exchange.account.repository.LedgerEntryRepository;
import com.lkj.crypto_exchange.account.repository.LedgerSum;
import com.lkj.crypto_exchange.account.service.AccountService;
import com.lkj.crypto_exchange.asset.Asset;
import com.lkj.crypto_exchange.auth.entity.User;
import com.lkj.crypto_exchange.auth.repository.RefreshTokenRepository;
import com.lkj.crypto_exchange.auth.repository.UserRepository;
import com.lkj.crypto_exchange.common.error.BusinessException;
import com.lkj.crypto_exchange.common.error.ErrorCode;
import com.lkj.crypto_exchange.market.Market;
import com.lkj.crypto_exchange.market.MarketLock;
import com.lkj.crypto_exchange.market.MarketLockRepository;
import com.lkj.crypto_exchange.order.entity.Order;
import com.lkj.crypto_exchange.order.entity.OrderSide;
import com.lkj.crypto_exchange.order.entity.OrderStatus;
import com.lkj.crypto_exchange.order.repository.OrderRepository;
import com.lkj.crypto_exchange.order.service.OrderService;
import com.lkj.crypto_exchange.order.service.OrderService.OrderResult;
import com.lkj.crypto_exchange.trade.entity.Trade;
import com.lkj.crypto_exchange.trade.repository.TradeRepository;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Random;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

@SpringBootTest
@ActiveProfiles("test")
class OrderMatchingTest {

	@Autowired
	private OrderService orderService;

	@Autowired
	private AccountService accountService;

	@Autowired
	private MarketLockRepository marketLockRepository;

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

	// 데이터가 남아 있으면 다른 테스트가 users를 지울 때 FK 오류가 나므로 끝난 뒤에도 비운다.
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
	void buy_tradesWithCheapestThenEarliestAtWaitingPrice() {
		Long erin = createUserWith("erin", "0", "1");
		Long bob = createUserWith("bob", "0", "0.5");
		Long dave = createUserWith("dave", "0", "0.5");
		Long carol = createUserWith("carol", "0", "0.4");
		Long me = createUserWith("me", "102", "0");
		Long erinOrder = place(erin, OrderSide.SELL, "103", "1").orderId();
		Long bobOrder = place(bob, OrderSide.SELL, "101", "0.5").orderId();
		Long daveOrder = place(dave, OrderSide.SELL, "101", "0.5").orderId();
		Long carolOrder = place(carol, OrderSide.SELL, "100", "0.4").orderId();

		OrderResult result = place(me, OrderSide.BUY, "102", "1");

		assertThat(result.status()).isEqualTo(OrderStatus.FILLED);
		assertThat(result.remainingQuantity()).isEqualByComparingTo("0");
		assertThat(tradesInOrder())
			.allSatisfy(trade -> assertThat(trade.getBuyOrderId()).isEqualTo(result.orderId()))
			.extracting(Trade::getSellOrderId, trade -> plain(trade.getPrice()), trade -> plain(trade.getQuantity()))
			.containsExactly(
				tuple(carolOrder, "100", "0.4"),
				tuple(bobOrder, "101", "0.5"),
				tuple(daveOrder, "101", "0.1")
			);
		assertOrder(carolOrder, "0", OrderStatus.FILLED);
		assertOrder(bobOrder, "0", OrderStatus.FILLED);
		assertOrder(daveOrder, "0.4", OrderStatus.OPEN);
		assertOrder(erinOrder, "1", OrderStatus.OPEN);
		// 40 + 50.5 + 10.1 = 100.6을 내고, 묶었던 102에서 남은 1.4를 돌려받는다.
		assertBalance(me, Asset.USDT, "1.4", "0");
		assertBalance(me, Asset.BTC, "1", "0");
		assertBalance(carol, Asset.USDT, "40", "0");
		assertBalance(bob, Asset.USDT, "50.5", "0");
		assertBalance(dave, Asset.USDT, "10.1", "0");
		assertBalance(dave, Asset.BTC, "0", "0.4");
		assertBalance(erin, Asset.BTC, "0", "1");
		assertLedgerMatchesBalances();
	}

	@Test
	void sell_tradesWithMostExpensiveBuyerAndWaitsWithRest() {
		Long low = createUserWith("low", "98", "0");
		Long high = createUserWith("high", "50.5", "0");
		Long me = createUserWith("me", "0", "1");
		Long lowOrder = place(low, OrderSide.BUY, "98", "1").orderId();
		Long highOrder = place(high, OrderSide.BUY, "101", "0.5").orderId();

		OrderResult result = place(me, OrderSide.SELL, "99", "1");

		assertThat(result.status()).isEqualTo(OrderStatus.OPEN);
		assertThat(result.remainingQuantity()).isEqualByComparingTo("0.5");
		assertOrder(highOrder, "0", OrderStatus.FILLED);
		assertOrder(lowOrder, "1", OrderStatus.OPEN);
		assertBalance(me, Asset.USDT, "50.5", "0");
		assertBalance(me, Asset.BTC, "0", "0.5");
		assertBalance(high, Asset.USDT, "0", "0");
		assertBalance(high, Asset.BTC, "0.5", "0");
		assertLedgerMatchesBalances();
	}

	@Test
	void noMatchingPrice_keepsBothOrdersWaiting() {
		Long seller = createUserWith("seller", "0", "1");
		Long buyer = createUserWith("buyer", "100", "0");
		Long sellOrder = place(seller, OrderSide.SELL, "100.01", "1").orderId();

		OrderResult result = place(buyer, OrderSide.BUY, "100", "1");

		assertThat(result.status()).isEqualTo(OrderStatus.OPEN);
		assertOrder(sellOrder, "1", OrderStatus.OPEN);
		assertThat(tradeRepository.count()).isZero();
		assertBalance(buyer, Asset.USDT, "0", "100");
	}

	@Test
	void ownOrders_doNotTradeWithEachOther() {
		Long me = createUserWith("me", "100", "1");
		place(me, OrderSide.SELL, "100", "1");

		OrderResult result = place(me, OrderSide.BUY, "100", "1");

		assertThat(result.status()).isEqualTo(OrderStatus.OPEN);
		assertThat(tradeRepository.count()).isZero();
	}

	@Test
	void smallestTrade_isSettledExactly() {
		Long seller = createUserWith("seller", "0", "1");
		Long buyer = createUserWith("buyer", "1", "0");
		place(seller, OrderSide.SELL, "0.01", "0.000001");

		place(buyer, OrderSide.BUY, "0.01", "0.000001");

		assertBalance(buyer, Asset.USDT, "0.99999999", "0");
		assertBalance(buyer, Asset.BTC, "0.000001", "0");
		assertBalance(seller, Asset.USDT, "0.00000001", "0");
	}

	@Test
	void everyMarketHasLockRow() {
		assertThat(marketLockRepository.findAll()).extracting(MarketLock::getMarket)
			.containsExactlyInAnyOrder(Market.values());
	}

	// 여러 명이 사고팔고 취소하고 입금하는 요청을 섞어 보낸다. 무엇이 체결될지는 매번 달라도 아래 규칙은 항상 지켜져야 한다.
	@Test
	void concurrentRequests_neverFailAndKeepMoneyConsistent() throws Exception {
		int users = 8;
		int rounds = 12;
		List<Long> userIds = new ArrayList<>();
		for (int i = 0; i < users; i++) {
			userIds.add(createUserWith("user" + i, "10000", "100"));
		}

		List<Throwable> failures = runConcurrently(userIds, userId -> {
			Random random = new Random(userId);
			for (int i = 0; i < rounds; i++) {
				OrderSide side = random.nextBoolean() ? OrderSide.BUY : OrderSide.SELL;
				String price = String.valueOf(98 + random.nextInt(5));
				String quantity = "0." + (1 + random.nextInt(9));
				Long orderId = place(userId, side, price, quantity).orderId();
				if (random.nextInt(3) == 0) {
					cancelUnlessFinished(userId, orderId);
				}
				accountService.deposit(userId, Asset.USDT, BigDecimal.ONE);
			}
		});

		assertThat(failures).isEmpty();
		assertThat(tradeRepository.count()).isPositive();
		assertThat(totalOf(Asset.USDT)).isEqualByComparingTo(String.valueOf(users * 10000 + users * rounds));
		assertThat(totalOf(Asset.BTC)).isEqualByComparingTo(String.valueOf(users * 100));
		assertLedgerMatchesBalances();
		assertLockedMatchesOpenOrders();
		assertNoTradableOrdersLeft();
	}

	private void cancelUnlessFinished(Long userId, Long orderId) {
		try {
			orderService.cancel(userId, orderId);
		} catch (BusinessException e) {
			if (e.getErrorCode() != ErrorCode.ORDER_NOT_OPEN) {
				throw e;
			}
		}
	}

	private List<Throwable> runConcurrently(List<Long> userIds, Consumer<Long> task) throws Exception {
		CountDownLatch start = new CountDownLatch(1);
		try (ExecutorService executor = Executors.newFixedThreadPool(userIds.size())) {
			List<Future<Throwable>> futures = new ArrayList<>();
			for (Long userId : userIds) {
				futures.add(executor.submit(() -> {
					start.await();
					return catchThrowable(() -> task.accept(userId));
				}));
			}
			start.countDown();

			List<Throwable> failures = new ArrayList<>();
			for (Future<Throwable> future : futures) {
				Throwable failure = future.get(60, TimeUnit.SECONDS);
				if (failure != null) {
					failures.add(failure);
				}
			}
			return failures;
		}
	}

	private BigDecimal totalOf(Asset asset) {
		return accountRepository.findAll().stream()
			.filter(account -> account.getAsset() == asset)
			.map(account -> account.getAvailable().add(account.getLocked()))
			.reduce(BigDecimal.ZERO, BigDecimal::add);
	}

	private void assertLedgerMatchesBalances() {
		assertThat(accountRepository.findAll()).isNotEmpty().allSatisfy(account -> {
			LedgerSum sum = ledgerEntryRepository.sumByAccountId(account.getId());
			assertThat(sum.available()).isEqualByComparingTo(account.getAvailable());
			assertThat(sum.locked()).isEqualByComparingTo(account.getLocked());
		});
	}

	private void assertLockedMatchesOpenOrders() {
		List<Order> openOrders = openOrders();
		assertThat(accountRepository.findAll()).allSatisfy(account -> {
			BigDecimal expected = openOrders.stream()
				.filter(order -> order.getUserId().equals(account.getUserId()))
				.filter(order -> order.getLockedAsset() == account.getAsset())
				.map(Order::getLockedAmount)
				.reduce(BigDecimal.ZERO, BigDecimal::add);
			assertThat(account.getLocked()).isEqualByComparingTo(expected);
		});
	}

	private void assertNoTradableOrdersLeft() {
		List<Order> openOrders = openOrders();
		for (Order buy : openOrders) {
			for (Order sell : openOrders) {
				if (buy.getSide() == OrderSide.BUY && sell.getSide() == OrderSide.SELL
					&& !buy.getUserId().equals(sell.getUserId())) {
					assertThat(buy.getPrice()).isLessThan(sell.getPrice());
				}
			}
		}
	}

	private List<Order> openOrders() {
		return orderRepository.findAll().stream().filter(order -> order.getStatus() == OrderStatus.OPEN).toList();
	}

	private List<Trade> tradesInOrder() {
		return tradeRepository.findAll().stream().sorted(Comparator.comparing(Trade::getId)).toList();
	}

	private void assertOrder(Long orderId, String remaining, OrderStatus status) {
		Order order = orderRepository.findById(orderId).orElseThrow();
		assertThat(order.getRemainingQuantity()).isEqualByComparingTo(remaining);
		assertThat(order.getStatus()).isEqualTo(status);
	}

	private void assertBalance(Long userId, Asset asset, String available, String locked) {
		Account account = accountRepository.findByUserIdAndAsset(userId, asset).orElseThrow();
		assertThat(account.getAvailable()).isEqualByComparingTo(available);
		assertThat(account.getLocked()).isEqualByComparingTo(locked);
	}

	private String plain(BigDecimal value) {
		return value.stripTrailingZeros().toPlainString();
	}

	private Long createUserWith(String name, String usdt, String btc) {
		Long userId = userRepository.save(User.create(name + "@example.com", "hash")).getId();
		depositIfPositive(userId, Asset.USDT, usdt);
		depositIfPositive(userId, Asset.BTC, btc);
		return userId;
	}

	private void depositIfPositive(Long userId, Asset asset, String amount) {
		if (new BigDecimal(amount).signum() > 0) {
			accountService.deposit(userId, asset, new BigDecimal(amount));
		}
	}

	private OrderResult place(Long userId, OrderSide side, String price, String quantity) {
		return orderService.place(
			userId, Market.BTC_USDT, side, new BigDecimal(price), new BigDecimal(quantity));
	}
}
