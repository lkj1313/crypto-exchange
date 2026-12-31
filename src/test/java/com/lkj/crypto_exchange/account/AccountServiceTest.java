package com.lkj.crypto_exchange.account;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowable;

import com.lkj.crypto_exchange.account.entity.Account;
import com.lkj.crypto_exchange.account.entity.LedgerEntry;
import com.lkj.crypto_exchange.account.entity.LedgerEntryType;
import com.lkj.crypto_exchange.account.entity.LedgerRefType;
import com.lkj.crypto_exchange.account.repository.AccountRepository;
import com.lkj.crypto_exchange.account.repository.LedgerEntryRepository;
import com.lkj.crypto_exchange.account.repository.LedgerSum;
import com.lkj.crypto_exchange.account.service.AccountService;
import com.lkj.crypto_exchange.account.service.AccountService.BalanceResult;
import com.lkj.crypto_exchange.account.service.AccountService.LedgerEntryResult;
import com.lkj.crypto_exchange.account.service.AccountService.LedgerPageResult;
import com.lkj.crypto_exchange.account.service.TradeSettlementCommand;
import com.lkj.crypto_exchange.asset.Asset;
import com.lkj.crypto_exchange.auth.entity.User;
import com.lkj.crypto_exchange.auth.repository.RefreshTokenRepository;
import com.lkj.crypto_exchange.auth.repository.UserRepository;
import com.lkj.crypto_exchange.common.error.BusinessException;
import com.lkj.crypto_exchange.common.error.ErrorCode;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CompletableFuture;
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
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.support.TransactionTemplate;

@SpringBootTest
@ActiveProfiles("test")
class AccountServiceTest {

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

	@Autowired
	private TransactionTemplate transactionTemplate;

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
	void deposit_increasesAvailableAndRecordsLedger() {
		Long userId = createUser("trader@example.com");

		BalanceResult result = accountService.deposit(userId, Asset.USDT, new BigDecimal("100"));

		assertThat(result.asset()).isEqualTo(Asset.USDT);
		assertThat(result.available()).isEqualByComparingTo("100");
		assertThat(result.locked()).isEqualByComparingTo("0");

		List<LedgerEntry> entries = ledgerEntryRepository.findAllByAccountIdOrderByIdDesc(result.accountId());
		assertThat(entries).hasSize(1);
		LedgerEntry entry = entries.getFirst();
		assertThat(entry.getDeltaAvailable()).isEqualByComparingTo("100");
		assertThat(entry.getDeltaLocked()).isEqualByComparingTo("0");
		assertThat(entry.getEntryType()).isEqualTo(LedgerEntryType.DEPOSIT);
		assertThat(entry.getRefType()).isEqualTo(LedgerRefType.FAUCET);
	}

	@Test
	void deposit_twice_accumulatesInSameAccountAndMatchesLedgerSum() {
		Long userId = createUser("trader@example.com");

		BalanceResult first = accountService.deposit(userId, Asset.USDT, new BigDecimal("100"));
		BalanceResult second = accountService.deposit(userId, Asset.USDT, new BigDecimal("50.5"));

		assertThat(second.accountId()).isEqualTo(first.accountId());
		assertThat(second.available()).isEqualByComparingTo("150.5");

		LedgerSum sum = ledgerEntryRepository.sumByAccountId(second.accountId());
		assertThat(sum.available()).isEqualByComparingTo(second.available());
		assertThat(sum.locked()).isEqualByComparingTo(second.locked());
	}

	@Test
	void lock_movesAvailableToLockedAndRecordsLedger() {
		Long userId = createUser("trader@example.com");
		accountService.deposit(userId, Asset.USDT, new BigDecimal("100"));

		BalanceResult result = accountService.lock(userId, Asset.USDT, new BigDecimal("60"), 1L);

		assertThat(result.available()).isEqualByComparingTo("40");
		assertThat(result.locked()).isEqualByComparingTo("60");

		LedgerEntry entry = ledgerEntryRepository.findAllByAccountIdOrderByIdDesc(result.accountId()).getFirst();
		assertThat(entry.getDeltaAvailable()).isEqualByComparingTo("-60");
		assertThat(entry.getDeltaLocked()).isEqualByComparingTo("60");
		assertThat(entry.getEntryType()).isEqualTo(LedgerEntryType.ORDER_LOCK);
		assertThat(entry.getRefType()).isEqualTo(LedgerRefType.ORDER);
		assertThat(entry.getRefId()).isEqualTo(1L);
	}

	@Test
	void lock_moreThanAvailable_isRejectedAndLeavesBalanceAndLedgerUnchanged() {
		Long userId = createUser("trader@example.com");
		accountService.deposit(userId, Asset.USDT, new BigDecimal("100"));
		accountService.lock(userId, Asset.USDT, new BigDecimal("60"), 1L);

		assertThatThrownBy(() -> accountService.lock(userId, Asset.USDT, new BigDecimal("60"), 2L))
			.isInstanceOfSatisfying(BusinessException.class,
				e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.INSUFFICIENT_BALANCE));

		Account account = accountRepository.findByUserIdAndAsset(userId, Asset.USDT).orElseThrow();
		assertThat(account.getAvailable()).isEqualByComparingTo("40");
		assertThat(account.getLocked()).isEqualByComparingTo("60");
		assertThat(ledgerEntryRepository.findAllByAccountIdOrderByIdDesc(account.getId())).hasSize(2);
	}

	@Test
	void unlock_returnsLockedToAvailableAndMatchesLedgerSum() {
		Long userId = createUser("trader@example.com");
		accountService.deposit(userId, Asset.USDT, new BigDecimal("100"));
		accountService.lock(userId, Asset.USDT, new BigDecimal("60"), 1L);

		BalanceResult result = accountService.unlock(userId, Asset.USDT, new BigDecimal("60"), 1L);

		assertThat(result.available()).isEqualByComparingTo("100");
		assertThat(result.locked()).isEqualByComparingTo("0");

		LedgerSum sum = ledgerEntryRepository.sumByAccountId(result.accountId());
		assertThat(sum.available()).isEqualByComparingTo(result.available());
		assertThat(sum.locked()).isEqualByComparingTo(result.locked());
	}

	@Test
	void settleTrade_belowOrderPrice_swapsAssetsAndRefundsDifference() {
		Long buyerId = createUser("buyer@example.com");
		Long sellerId = createUser("seller@example.com");
		depositAndLock(buyerId, Asset.USDT, "100", 1L);
		depositAndLock(sellerId, Asset.BTC, "1", 2L);

		accountService.settleTrade(trade(10L, buyerId, sellerId, "95", "100", "1"));

		assertBalance(buyerId, Asset.USDT, "5", "0");
		assertBalance(buyerId, Asset.BTC, "1", "0");
		assertBalance(sellerId, Asset.USDT, "95", "0");
		assertBalance(sellerId, Asset.BTC, "0", "0");
		assertThat(tradeEntries(10L)).extracting(LedgerEntry::getEntryType)
			.containsExactlyInAnyOrder(
				LedgerEntryType.TRADE_SETTLE,
				LedgerEntryType.TRADE_SETTLE,
				LedgerEntryType.TRADE_SETTLE,
				LedgerEntryType.TRADE_SETTLE,
				LedgerEntryType.PRICE_REFUND
			);
	}

	@Test
	void settleTrade_atOrderPrice_recordsNoRefund() {
		Long buyerId = createUser("buyer@example.com");
		Long sellerId = createUser("seller@example.com");
		depositAndLock(buyerId, Asset.USDT, "100", 1L);
		depositAndLock(sellerId, Asset.BTC, "1", 2L);

		accountService.settleTrade(trade(10L, buyerId, sellerId, "100", "100", "1"));

		assertBalance(buyerId, Asset.USDT, "0", "0");
		assertBalance(sellerId, Asset.USDT, "100", "0");
		assertThat(tradeEntries(10L)).hasSize(4)
			.extracting(LedgerEntry::getEntryType)
			.containsOnly(LedgerEntryType.TRADE_SETTLE);
	}

	@Test
	void settleTrade_whenSellerAssetIsNotLocked_rollsBackEverything() {
		Long buyerId = createUser("buyer@example.com");
		Long sellerId = createUser("seller@example.com");
		depositAndLock(buyerId, Asset.USDT, "100", 1L);
		accountService.deposit(sellerId, Asset.BTC, new BigDecimal("1"));

		assertThatThrownBy(() -> accountService.settleTrade(trade(10L, buyerId, sellerId, "95", "100", "1")))
			.isInstanceOf(IllegalStateException.class);

		assertBalance(buyerId, Asset.USDT, "0", "100");
		assertBalance(buyerId, Asset.BTC, "0", "0");
		assertBalance(sellerId, Asset.USDT, "0", "0");
		assertBalance(sellerId, Asset.BTC, "1", "0");
		assertThat(tradeEntries(10L)).isEmpty();
	}

	@Test
	void settleTrade_sameTradeTwice_isAppliedOnlyOnce() {
		Long buyerId = createUser("buyer@example.com");
		Long sellerId = createUser("seller@example.com");
		depositAndLock(buyerId, Asset.USDT, "200", 1L);
		depositAndLock(sellerId, Asset.BTC, "2", 2L);
		TradeSettlementCommand command = trade(10L, buyerId, sellerId, "100", "100", "1");

		accountService.settleTrade(command);
		Throwable secondAttempt = catchThrowable(() -> accountService.settleTrade(command));

		assertBalance(buyerId, Asset.USDT, "0", "100");
		assertBalance(buyerId, Asset.BTC, "1", "0");
		assertBalance(sellerId, Asset.USDT, "100", "0");
		assertBalance(sellerId, Asset.BTC, "0", "1");
		assertThat(tradeEntries(10L)).hasSize(4);
		assertThat(secondAttempt).isInstanceOf(DataIntegrityViolationException.class);
	}

	@Test
	void lock_concurrently_neverLocksMoreThanAvailable() throws Exception {
		Long userId = createUser("trader@example.com");
		accountService.deposit(userId, Asset.USDT, new BigDecimal("100"));

		List<Runnable> orders = new ArrayList<>();
		for (long orderId = 1; orderId <= 10; orderId++) {
			long id = orderId;
			orders.add(() -> accountService.lock(userId, Asset.USDT, new BigDecimal("30"), id));
		}
		List<Throwable> failures = runConcurrently(orders);

		assertBalance(userId, Asset.USDT, "10", "90");
		assertThat(failures).hasSize(7).allSatisfy(failure ->
			assertThat(failure).isInstanceOfSatisfying(BusinessException.class,
				e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.INSUFFICIENT_BALANCE)));
	}

	@Test
	void deposit_concurrentlyIntoNewAccount_losesNothing() throws Exception {
		Long userId = createUser("trader@example.com");

		List<Throwable> failures = runConcurrently(Collections.nCopies(10,
			() -> accountService.deposit(userId, Asset.USDT, new BigDecimal("10"))));

		assertThat(failures).isEmpty();
		assertBalance(userId, Asset.USDT, "100", "0");
	}

	@Test
	void settleTrade_concurrentlyInOppositeDirections_completesWithoutDeadlock() throws Exception {
		Long aliceId = createUser("alice@example.com");
		Long bobId = createUser("bob@example.com");
		depositAndLock(aliceId, Asset.USDT, "100", 1L);
		depositAndLock(aliceId, Asset.BTC, "10", 2L);
		depositAndLock(bobId, Asset.USDT, "100", 3L);
		depositAndLock(bobId, Asset.BTC, "10", 4L);

		List<Runnable> trades = new ArrayList<>();
		for (long i = 1; i <= 10; i++) {
			TradeSettlementCommand aliceBuys = trade(i, aliceId, bobId, "10", "10", "1");
			TradeSettlementCommand bobBuys = trade(100 + i, bobId, aliceId, "10", "10", "1");
			trades.add(() -> accountService.settleTrade(aliceBuys));
			trades.add(() -> accountService.settleTrade(bobBuys));
		}
		List<Throwable> failures = runConcurrently(trades);

		assertThat(failures).isEmpty();
		assertBalance(aliceId, Asset.USDT, "100", "0");
		assertBalance(aliceId, Asset.BTC, "10", "0");
		assertBalance(bobId, Asset.USDT, "100", "0");
		assertBalance(bobId, Asset.BTC, "10", "0");
	}

	private List<Throwable> runConcurrently(List<Runnable> tasks) throws Exception {
		CountDownLatch start = new CountDownLatch(1);
		try (ExecutorService executor = Executors.newFixedThreadPool(tasks.size())) {
			List<Future<Throwable>> futures = new ArrayList<>();
			for (Runnable task : tasks) {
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

	@Test
	void settleTrade_accountCreatedByAnotherRequestMeanwhile_isUsed() {
		Long buyerId = createUser("buyer@example.com");
		Long sellerId = createUser("seller@example.com");
		depositAndLock(buyerId, Asset.USDT, "100", 1L);
		depositAndLock(sellerId, Asset.BTC, "1", 2L);

		transactionTemplate.executeWithoutResult(status -> {
			assertThat(accountRepository.findIdByUserIdAndAsset(buyerId, Asset.BTC)).isEmpty();
			CompletableFuture
				.runAsync(() -> accountService.deposit(buyerId, Asset.BTC, new BigDecimal("5")))
				.orTimeout(10, TimeUnit.SECONDS)
				.join();
			accountService.settleTrade(new TradeSettlementCommand(
				1L, buyerId, sellerId, Asset.BTC, Asset.USDT,
				new BigDecimal("100"), new BigDecimal("100"), BigDecimal.ONE));
		});

		assertThat(accountRepository.findByUserIdAndAsset(buyerId, Asset.BTC).orElseThrow().getAvailable())
			.isEqualByComparingTo("6");
	}

	@Test
	void getLedgerEntries_returnsNewestFirst() {
		Long userId = createUser("trader@example.com");
		accountService.deposit(userId, Asset.USDT, new BigDecimal("1000"));
		accountService.lock(userId, Asset.USDT, new BigDecimal("300"), 1L);

		LedgerPageResult page = accountService.getLedgerEntries(userId, Asset.USDT, null);

		assertThat(page.nextCursor()).isNull();
		assertThat(page.entries()).extracting(LedgerEntryResult::type)
			.containsExactly(LedgerEntryType.ORDER_LOCK, LedgerEntryType.DEPOSIT);
		LedgerEntryResult lock = page.entries().getFirst();
		assertThat(lock.deltaAvailable()).isEqualByComparingTo("-300");
		assertThat(lock.deltaLocked()).isEqualByComparingTo("300");
		assertThat(lock.createdAt()).isNotNull();
	}

	@Test
	void getLedgerEntries_newEntryWhileReading_doesNotRepeatOrSkip() {
		Long userId = createUser("trader@example.com");
		depositOneToN(userId, 45);

		LedgerPageResult first = accountService.getLedgerEntries(userId, Asset.USDT, null);
		accountService.deposit(userId, Asset.USDT, new BigDecimal("999"));
		LedgerPageResult second = accountService.getLedgerEntries(userId, Asset.USDT, first.nextCursor());
		LedgerPageResult third = accountService.getLedgerEntries(userId, Asset.USDT, second.nextCursor());

		assertThat(amounts(first)).containsExactlyElementsOf(descending(45, 26));
		assertThat(amounts(second)).containsExactlyElementsOf(descending(25, 6));
		assertThat(amounts(third)).containsExactlyElementsOf(descending(5, 1));
		assertThat(third.nextCursor()).isNull();
	}

	@Test
	void getLedgerEntries_exactlyOnePage_hasNoNextCursor() {
		Long userId = createUser("trader@example.com");
		depositOneToN(userId, 20);

		LedgerPageResult page = accountService.getLedgerEntries(userId, Asset.USDT, null);

		assertThat(page.entries()).hasSize(20);
		assertThat(page.nextCursor()).isNull();
	}

	@Test
	void getLedgerEntries_returnsOnlyOwnEntriesOfThatAsset() {
		Long aliceId = createUser("alice@example.com");
		Long bobId = createUser("bob@example.com");
		accountService.deposit(aliceId, Asset.USDT, new BigDecimal("1"));
		accountService.deposit(aliceId, Asset.BTC, new BigDecimal("2"));
		accountService.deposit(bobId, Asset.USDT, new BigDecimal("3"));

		assertThat(amounts(accountService.getLedgerEntries(aliceId, Asset.USDT, null))).containsExactly(1);
		assertThat(amounts(accountService.getLedgerEntries(aliceId, Asset.USDT, Long.MAX_VALUE))).containsExactly(1);
	}

	@Test
	void getLedgerEntries_withoutAccount_returnsEmptyAndCreatesNoAccount() {
		Long userId = createUser("trader@example.com");

		LedgerPageResult page = accountService.getLedgerEntries(userId, Asset.USDT, null);

		assertThat(page.entries()).isEmpty();
		assertThat(page.nextCursor()).isNull();
		assertThat(accountRepository.count()).isZero();
	}

	private void depositOneToN(Long userId, int n) {
		for (int amount = 1; amount <= n; amount++) {
			accountService.deposit(userId, Asset.USDT, BigDecimal.valueOf(amount));
		}
	}

	private List<Integer> amounts(LedgerPageResult page) {
		return page.entries().stream().map(entry -> entry.deltaAvailable().intValueExact()).toList();
	}

	private List<Integer> descending(int from, int to) {
		List<Integer> numbers = new ArrayList<>();
		for (int number = from; number >= to; number--) {
			numbers.add(number);
		}
		return numbers;
	}

	private Long createUser(String email) {
		return userRepository.save(User.create(email, "hash")).getId();
	}

	private void depositAndLock(Long userId, Asset asset, String amount, Long orderId) {
		accountService.deposit(userId, asset, new BigDecimal(amount));
		accountService.lock(userId, asset, new BigDecimal(amount), orderId);
	}

	private TradeSettlementCommand trade(
		Long tradeId,
		Long buyerId,
		Long sellerId,
		String tradePrice,
		String buyerOrderPrice,
		String quantity
	) {
		return new TradeSettlementCommand(
			tradeId,
			buyerId,
			sellerId,
			Asset.BTC,
			Asset.USDT,
			new BigDecimal(tradePrice),
			new BigDecimal(buyerOrderPrice),
			new BigDecimal(quantity)
		);
	}

	private List<LedgerEntry> tradeEntries(Long tradeId) {
		return ledgerEntryRepository.findAll().stream()
			.filter(entry -> entry.getRefType() == LedgerRefType.TRADE && tradeId.equals(entry.getRefId()))
			.toList();
	}

	private void assertBalance(Long userId, Asset asset, String available, String locked) {
		Account account = accountRepository.findByUserIdAndAsset(userId, asset).orElseThrow();
		assertThat(account.getAvailable()).isEqualByComparingTo(available);
		assertThat(account.getLocked()).isEqualByComparingTo(locked);

		LedgerSum sum = ledgerEntryRepository.sumByAccountId(account.getId());
		assertThat(sum.available()).isEqualByComparingTo(available);
		assertThat(sum.locked()).isEqualByComparingTo(locked);
	}
}
