package com.lkj.crypto_exchange.order;

import static org.assertj.core.api.Assertions.assertThat;

import com.lkj.crypto_exchange.account.repository.AccountRepository;
import com.lkj.crypto_exchange.account.repository.LedgerEntryRepository;
import com.lkj.crypto_exchange.account.service.AccountService;
import com.lkj.crypto_exchange.asset.Asset;
import com.lkj.crypto_exchange.auth.entity.User;
import com.lkj.crypto_exchange.auth.repository.RefreshTokenRepository;
import com.lkj.crypto_exchange.auth.repository.UserRepository;
import com.lkj.crypto_exchange.market.Market;
import com.lkj.crypto_exchange.order.entity.OrderSide;
import com.lkj.crypto_exchange.order.repository.OrderRepository;
import com.lkj.crypto_exchange.order.repository.PriceLevel;
import com.lkj.crypto_exchange.order.service.OrderBookService;
import com.lkj.crypto_exchange.order.service.OrderBookService.OrderBookResult;
import com.lkj.crypto_exchange.order.service.OrderService;
import com.lkj.crypto_exchange.trade.repository.TradeRepository;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

@SpringBootTest
@ActiveProfiles("test")
class OrderBookServiceTest {

	@Autowired
	private OrderBookService orderBookService;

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
	void getOrderBook_groupsByPriceFromBestPrice() {
		Long bob = createUser("bob");
		Long dave = createUser("dave");
		place(bob, OrderSide.SELL, "103", "0.5");
		place(bob, OrderSide.SELL, "101", "0.5");
		place(dave, OrderSide.SELL, "101", "0.7");
		place(bob, OrderSide.BUY, "98", "2");
		place(dave, OrderSide.BUY, "99", "0.3");
		place(bob, OrderSide.BUY, "99", "0.1");

		OrderBookResult orderBook = orderBookService.getOrderBook(Market.BTC_USDT);

		assertThat(summaries(orderBook.sells())).containsExactly("101 x 1.2", "103 x 0.5");
		assertThat(summaries(orderBook.buys())).containsExactly("99 x 0.4", "98 x 2");
	}

	@Test
	void getOrderBook_countsOnlyWhatIsStillWaiting() {
		Long bob = createUser("bob");
		Long alice = createUser("alice");
		place(bob, OrderSide.SELL, "100", "1");
		place(bob, OrderSide.SELL, "101", "1");
		Long canceledId = place(bob, OrderSide.SELL, "102", "1");
		orderService.cancel(bob, canceledId);
		place(alice, OrderSide.BUY, "101", "1.4");

		OrderBookResult orderBook = orderBookService.getOrderBook(Market.BTC_USDT);

		assertThat(summaries(orderBook.sells())).containsExactly("101 x 0.6");
		assertThat(orderBook.buys()).isEmpty();
	}

	@Test
	void getOrderBook_showsOnlyTenBestPricesOfEachSide() {
		Long bob = createUser("bob");
		for (int i = 0; i < 12; i++) {
			place(bob, OrderSide.SELL, String.valueOf(112 - i), "1");
			place(bob, OrderSide.BUY, String.valueOf(88 + i), "1");
		}

		OrderBookResult orderBook = orderBookService.getOrderBook(Market.BTC_USDT);

		assertThat(summaries(orderBook.sells())).hasSize(10).startsWith("101 x 1").endsWith("110 x 1");
		assertThat(summaries(orderBook.buys())).hasSize(10).startsWith("99 x 1").endsWith("90 x 1");
	}

	// 내 주문끼리는 거래하지 않으므로 사는 가격이 파는 가격보다 높아도 둘 다 남는다.
	@Test
	void getOrderBook_ownCrossedOrders_areBothShown() {
		Long bob = createUser("bob");
		place(bob, OrderSide.SELL, "100", "1");
		place(bob, OrderSide.BUY, "102", "1");

		OrderBookResult orderBook = orderBookService.getOrderBook(Market.BTC_USDT);

		assertThat(summaries(orderBook.sells())).containsExactly("100 x 1");
		assertThat(summaries(orderBook.buys())).containsExactly("102 x 1");
	}

	@Test
	void getOrderBook_withoutOrders_returnsEmptySides() {
		OrderBookResult orderBook = orderBookService.getOrderBook(Market.BTC_USDT);

		assertThat(orderBook.sells()).isEmpty();
		assertThat(orderBook.buys()).isEmpty();
	}

	private List<String> summaries(List<PriceLevel> levels) {
		return levels.stream().map(level -> plain(level.price()) + " x " + plain(level.quantity())).toList();
	}

	private String plain(BigDecimal number) {
		return number.stripTrailingZeros().toPlainString();
	}

	private Long createUser(String name) {
		Long userId = userRepository.save(User.create(name + "@example.com", "hash")).getId();
		accountService.deposit(userId, Asset.USDT, new BigDecimal("10000"));
		accountService.deposit(userId, Asset.BTC, new BigDecimal("100"));
		return userId;
	}

	private Long place(Long userId, OrderSide side, String price, String quantity) {
		return orderService.place(
			userId, Market.BTC_USDT, side, new BigDecimal(price), new BigDecimal(quantity)).orderId();
	}
}
