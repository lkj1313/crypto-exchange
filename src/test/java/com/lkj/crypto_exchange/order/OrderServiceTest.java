package com.lkj.crypto_exchange.order;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowable;

import com.lkj.crypto_exchange.account.entity.Account;
import com.lkj.crypto_exchange.account.entity.LedgerEntry;
import com.lkj.crypto_exchange.account.entity.LedgerEntryType;
import com.lkj.crypto_exchange.account.entity.LedgerRefType;
import com.lkj.crypto_exchange.account.repository.AccountRepository;
import com.lkj.crypto_exchange.account.repository.LedgerEntryRepository;
import com.lkj.crypto_exchange.account.service.AccountService;
import com.lkj.crypto_exchange.account.service.TradeSettlementCommand;
import com.lkj.crypto_exchange.asset.Asset;
import com.lkj.crypto_exchange.auth.entity.User;
import com.lkj.crypto_exchange.auth.repository.RefreshTokenRepository;
import com.lkj.crypto_exchange.auth.repository.UserRepository;
import com.lkj.crypto_exchange.common.error.BusinessException;
import com.lkj.crypto_exchange.common.error.ErrorCode;
import com.lkj.crypto_exchange.market.Market;
import com.lkj.crypto_exchange.order.entity.OrderSide;
import com.lkj.crypto_exchange.order.entity.OrderStatus;
import com.lkj.crypto_exchange.order.repository.OrderRepository;
import com.lkj.crypto_exchange.order.service.OrderService;
import com.lkj.crypto_exchange.order.service.OrderService.OrderResult;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

@SpringBootTest
@ActiveProfiles("test")
class OrderServiceTest {

	@Autowired
	private OrderService orderService;

	@Autowired
	private AccountService accountService;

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

	@Autowired
	private JdbcTemplate jdbcTemplate;

	// 주문·계좌가 남아 있으면 다른 테스트가 users를 지울 때 FK 오류가 나므로 끝난 뒤에도 비운다.
	@BeforeEach
	@AfterEach
	void cleanUp() {
		orderRepository.deleteAllInBatch();
		ledgerEntryRepository.deleteAllInBatch();
		accountRepository.deleteAllInBatch();
		refreshTokenRepository.deleteAllInBatch();
		userRepository.deleteAllInBatch();
	}

	@Test
	void place_buy_locksPriceTimesQuantityInQuoteAsset() {
		Long userId = createUser("trader@example.com");
		accountService.deposit(userId, Asset.USDT, new BigDecimal("150"));

		OrderResult result = place(userId, OrderSide.BUY, "200", "0.5");

		assertThat(result.orderId()).isNotNull();
		assertThat(result.status()).isEqualTo(OrderStatus.OPEN);
		assertThat(result.remainingQuantity()).isEqualByComparingTo("0.5");
		assertThat(orderRepository.findById(result.orderId())).isPresent();
		assertBalance(userId, Asset.USDT, "50", "100");
	}

	@Test
	void place_sell_locksQuantityInBaseAsset() {
		Long userId = createUser("trader@example.com");
		accountService.deposit(userId, Asset.BTC, new BigDecimal("3"));

		place(userId, OrderSide.SELL, "200", "0.5");

		assertBalance(userId, Asset.BTC, "2.5", "0.5");
	}

	@Test
	void place_smallestPriceAndQuantity_locksExactAmount() {
		Long userId = createUser("trader@example.com");
		accountService.deposit(userId, Asset.USDT, new BigDecimal("1"));

		place(userId, OrderSide.BUY, "0.01", "0.000001");

		assertBalance(userId, Asset.USDT, "0.99999999", "0.00000001");
	}

	@Test
	void place_recordsOrderIdInLedger() {
		Long userId = createUser("trader@example.com");
		accountService.deposit(userId, Asset.USDT, new BigDecimal("100"));

		OrderResult result = place(userId, OrderSide.BUY, "100", "1");

		LedgerEntry entry = ledgerEntryRepository
			.findAllByAccountIdOrderByIdDesc(findAccount(userId, Asset.USDT).getId())
			.getFirst();
		assertThat(entry.getEntryType()).isEqualTo(LedgerEntryType.ORDER_LOCK);
		assertThat(entry.getRefType()).isEqualTo(LedgerRefType.ORDER);
		assertThat(entry.getRefId()).isEqualTo(result.orderId());
	}

	@Test
	void place_insufficientBalance_leavesNoOrderAndKeepsBalance() {
		Long userId = createUser("trader@example.com");
		accountService.deposit(userId, Asset.USDT, new BigDecimal("99.99"));

		assertInsufficientBalance(userId);

		assertThat(orderRepository.count()).isZero();
		assertBalance(userId, Asset.USDT, "99.99", "0");
	}

	@Test
	void place_withoutAccount_leavesNoOrder() {
		Long userId = createUser("trader@example.com");

		assertInsufficientBalance(userId);

		assertThat(orderRepository.count()).isZero();
	}

	@Test
	void cancel_returnsLockedMoneyAndRecordsLedger() {
		Long userId = createUser("trader@example.com");
		accountService.deposit(userId, Asset.USDT, new BigDecimal("150"));
		Long orderId = place(userId, OrderSide.BUY, "100", "1").orderId();

		OrderResult result = orderService.cancel(userId, orderId);

		assertThat(result.status()).isEqualTo(OrderStatus.CANCELED);
		assertThat(findStatus(orderId)).isEqualTo(OrderStatus.CANCELED);
		assertBalance(userId, Asset.USDT, "150", "0");
		LedgerEntry entry = ledgerEntryRepository
			.findAllByAccountIdOrderByIdDesc(findAccount(userId, Asset.USDT).getId())
			.getFirst();
		assertThat(entry.getEntryType()).isEqualTo(LedgerEntryType.ORDER_UNLOCK);
		assertThat(entry.getRefId()).isEqualTo(orderId);
	}

	@Test
	void cancel_sellOrder_returnsBaseAsset() {
		Long userId = createUser("trader@example.com");
		accountService.deposit(userId, Asset.BTC, new BigDecimal("3"));
		Long orderId = place(userId, OrderSide.SELL, "100", "1").orderId();

		orderService.cancel(userId, orderId);

		assertBalance(userId, Asset.BTC, "3", "0");
	}

	@Test
	void cancel_partiallyFilledOrder_returnsOnlyRemainingPart() {
		Long buyerId = createUser("buyer@example.com");
		Long sellerId = createUser("seller@example.com");
		accountService.deposit(buyerId, Asset.USDT, new BigDecimal("100"));
		accountService.deposit(sellerId, Asset.BTC, new BigDecimal("0.6"));
		Long orderId = place(buyerId, OrderSide.BUY, "100", "1").orderId();
		place(sellerId, OrderSide.SELL, "100", "0.6");
		fill(orderId, buyerId, sellerId, "0.6", "0.4");

		OrderResult result = orderService.cancel(buyerId, orderId);

		assertThat(result.remainingQuantity()).isEqualByComparingTo("0.4");
		assertBalance(buyerId, Asset.USDT, "40", "0");
		assertBalance(buyerId, Asset.BTC, "0.6", "0");
	}

	@Test
	void cancel_otherUsersOrder_looksLikeMissingOrder() {
		Long ownerId = createUser("owner@example.com");
		Long otherId = createUser("other@example.com");
		accountService.deposit(ownerId, Asset.USDT, new BigDecimal("100"));
		Long orderId = place(ownerId, OrderSide.BUY, "100", "1").orderId();

		assertCancelFails(otherId, orderId, ErrorCode.ORDER_NOT_FOUND);
		assertCancelFails(ownerId, orderId + 1, ErrorCode.ORDER_NOT_FOUND);

		assertThat(findStatus(orderId)).isEqualTo(OrderStatus.OPEN);
		assertBalance(ownerId, Asset.USDT, "0", "100");
	}

	@Test
	void cancel_finishedOrder_isRejected() {
		Long userId = createUser("trader@example.com");
		accountService.deposit(userId, Asset.USDT, new BigDecimal("200"));
		Long canceledId = place(userId, OrderSide.BUY, "100", "1").orderId();
		Long filledId = place(userId, OrderSide.BUY, "100", "1").orderId();
		orderService.cancel(userId, canceledId);
		jdbcTemplate.update("UPDATE orders SET status = 'FILLED', remaining_quantity = 0 WHERE id = ?", filledId);

		assertCancelFails(userId, canceledId, ErrorCode.ORDER_NOT_OPEN);
		assertCancelFails(userId, filledId, ErrorCode.ORDER_NOT_OPEN);

		assertBalance(userId, Asset.USDT, "100", "100");
	}

	// 다른 주문의 동결액이 남아 있어도 그 돈까지 풀리면 안 되므로 주문을 두 개 넣어 둔다.
	@Test
	void cancel_sameOrderConcurrently_returnsMoneyOnce() throws Exception {
		Long userId = createUser("trader@example.com");
		accountService.deposit(userId, Asset.USDT, new BigDecimal("200"));
		Long orderId = place(userId, OrderSide.BUY, "100", "1").orderId();
		place(userId, OrderSide.BUY, "100", "1");

		List<Throwable> failures = runConcurrently(5, () -> orderService.cancel(userId, orderId));

		assertThat(failures).hasSize(4).allSatisfy(failure ->
			assertThat(failure).isInstanceOfSatisfying(BusinessException.class,
				e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.ORDER_NOT_OPEN)));
		assertBalance(userId, Asset.USDT, "100", "100");
	}

	private List<Throwable> runConcurrently(int count, Runnable task) throws Exception {
		CountDownLatch start = new CountDownLatch(1);
		try (ExecutorService executor = Executors.newFixedThreadPool(count)) {
			List<Future<Throwable>> futures = new ArrayList<>();
			for (int i = 0; i < count; i++) {
				futures.add(executor.submit(() -> {
					start.await();
					return catchThrowable(task::run);
				}));
			}
			start.countDown();

			List<Throwable> failures = new ArrayList<>();
			for (Future<Throwable> future : futures) {
				Throwable failure = future.get(30, TimeUnit.SECONDS);
				if (failure != null) {
					failures.add(failure);
				}
			}
			return failures;
		}
	}

	// 체결 기능이 아직 없어서 돈은 정산으로 옮기고 남은 수량은 직접 줄인다.
	private void fill(Long orderId, Long buyerId, Long sellerId, String filled, String remaining) {
		BigDecimal price = new BigDecimal("100");
		accountService.settleTrade(new TradeSettlementCommand(
			1L, buyerId, sellerId, Asset.BTC, Asset.USDT, price, price, new BigDecimal(filled)));
		jdbcTemplate.update(
			"UPDATE orders SET remaining_quantity = ? WHERE id = ?", new BigDecimal(remaining), orderId);
	}

	private void assertCancelFails(Long userId, Long orderId, ErrorCode expected) {
		assertThatThrownBy(() -> orderService.cancel(userId, orderId))
			.isInstanceOfSatisfying(BusinessException.class,
				e -> assertThat(e.getErrorCode()).isEqualTo(expected));
	}

	private OrderStatus findStatus(Long orderId) {
		return orderRepository.findById(orderId).orElseThrow().getStatus();
	}

	private void assertInsufficientBalance(Long userId) {
		assertThatThrownBy(() -> place(userId, OrderSide.BUY, "100", "1"))
			.isInstanceOfSatisfying(BusinessException.class,
				e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.INSUFFICIENT_BALANCE));
	}

	private void assertBalance(Long userId, Asset asset, String available, String locked) {
		Account account = findAccount(userId, asset);
		assertThat(account.getAvailable()).isEqualByComparingTo(available);
		assertThat(account.getLocked()).isEqualByComparingTo(locked);
	}

	private Account findAccount(Long userId, Asset asset) {
		return accountRepository.findByUserIdAndAsset(userId, asset).orElseThrow();
	}

	private Long createUser(String email) {
		return userRepository.save(User.create(email, "hash")).getId();
	}

	private OrderResult place(Long userId, OrderSide side, String price, String quantity) {
		return orderService.place(
			userId, Market.BTC_USDT, side, new BigDecimal(price), new BigDecimal(quantity));
	}
}
