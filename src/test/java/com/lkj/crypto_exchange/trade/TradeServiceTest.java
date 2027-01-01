package com.lkj.crypto_exchange.trade;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.lkj.crypto_exchange.account.repository.AccountRepository;
import com.lkj.crypto_exchange.account.repository.LedgerEntryRepository;
import com.lkj.crypto_exchange.account.service.AccountService;
import com.lkj.crypto_exchange.asset.Asset;
import com.lkj.crypto_exchange.auth.entity.User;
import com.lkj.crypto_exchange.auth.repository.RefreshTokenRepository;
import com.lkj.crypto_exchange.auth.repository.UserRepository;
import com.lkj.crypto_exchange.common.error.BusinessException;
import com.lkj.crypto_exchange.common.error.ErrorCode;
import com.lkj.crypto_exchange.market.Market;
import com.lkj.crypto_exchange.order.entity.OrderSide;
import com.lkj.crypto_exchange.order.repository.OrderRepository;
import com.lkj.crypto_exchange.order.service.OrderService;
import com.lkj.crypto_exchange.trade.entity.Trade;
import com.lkj.crypto_exchange.trade.repository.TradeRepository;
import com.lkj.crypto_exchange.trade.service.TradeService;
import com.lkj.crypto_exchange.trade.service.TradeService.TradePageResult;
import com.lkj.crypto_exchange.trade.service.TradeService.TradeResult;
import java.math.BigDecimal;
import java.util.Comparator;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

@SpringBootTest
@ActiveProfiles("test")
class TradeServiceTest {

	@Autowired
	private TradeService tradeService;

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

	@Autowired
	private JdbcTemplate jdbcTemplate;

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
	void getTrades_buyerAndSellersEachSeeTradesOfTheirOwnOrder() {
		Long me = createUser("me", Asset.USDT, "102");
		Long carol = createUser("carol", Asset.BTC, "1");
		Long dave = createUser("dave", Asset.BTC, "1");
		Long carolOrderId = place(carol, OrderSide.SELL, "100", "0.4");
		Long daveOrderId = place(dave, OrderSide.SELL, "101", "1");
		Long myOrderId = place(me, OrderSide.BUY, "102", "1");

		assertThat(summaries(tradeService.getTrades(me, myOrderId, null))).containsExactly("101 x 0.6", "100 x 0.4");
		assertThat(summaries(tradeService.getTrades(carol, carolOrderId, null))).containsExactly("100 x 0.4");
		assertThat(summaries(tradeService.getTrades(dave, daveOrderId, null))).containsExactly("101 x 0.6");
	}

	@Test
	void getTrades_excludesTradesOfMyOtherOrders() {
		Long me = createUser("me", Asset.USDT, "300");
		Long carol = createUser("carol", Asset.BTC, "2");
		Long firstOrderId = place(me, OrderSide.BUY, "101", "1");
		Long secondOrderId = place(me, OrderSide.BUY, "100", "1");
		place(carol, OrderSide.SELL, "100", "2");

		assertThat(summaries(tradeService.getTrades(me, firstOrderId, null))).containsExactly("101 x 1");
		assertThat(summaries(tradeService.getTrades(me, secondOrderId, null))).containsExactly("100 x 1");
	}

	// 나와 거래한 상대라도 내 주문의 나머지 거래까지 볼 수는 없다.
	@Test
	void getTrades_otherUsersOrder_looksLikeMissingOrder() {
		Long me = createUser("me", Asset.USDT, "100");
		Long carol = createUser("carol", Asset.BTC, "1");
		Long myOrderId = place(me, OrderSide.BUY, "100", "1");
		Long carolOrderId = place(carol, OrderSide.SELL, "100", "1");

		assertOrderNotFound(carol, myOrderId);
		assertOrderNotFound(me, carolOrderId);
		assertOrderNotFound(me, carolOrderId + 1);
	}

	@Test
	void getTrades_orderWithoutTrades_returnsEmpty() {
		Long me = createUser("me", Asset.USDT, "100");
		Long orderId = place(me, OrderSide.BUY, "100", "1");

		TradePageResult page = tradeService.getTrades(me, orderId, null);

		assertThat(page.trades()).isEmpty();
		assertThat(page.nextCursor()).isNull();
	}

	@Test
	void getTrades_newTradeWhileReading_doesNotRepeatOrSkip() {
		Long seller = createUser("seller", Asset.BTC, "46");
		Long buyer = createUser("buyer", Asset.USDT, "46");
		Long sellOrderId = place(seller, OrderSide.SELL, "1", "46");
		buyOneByOne(buyer, 45);
		List<Long> newestFirst = findAllTradeIdsNewestFirst();

		TradePageResult first = tradeService.getTrades(seller, sellOrderId, null);
		buyOneByOne(buyer, 1);
		TradePageResult second = tradeService.getTrades(seller, sellOrderId, first.nextCursor());
		TradePageResult third = tradeService.getTrades(seller, sellOrderId, second.nextCursor());

		assertThat(newestFirst).hasSize(45);
		assertThat(tradeIds(first)).containsExactlyElementsOf(newestFirst.subList(0, 20));
		assertThat(tradeIds(second)).containsExactlyElementsOf(newestFirst.subList(20, 40));
		assertThat(tradeIds(third)).containsExactlyElementsOf(newestFirst.subList(40, 45));
		assertThat(third.nextCursor()).isNull();
	}

	@Test
	void getTrades_exactlyOnePage_hasNoNextCursor() {
		Long seller = createUser("seller", Asset.BTC, "20");
		Long buyer = createUser("buyer", Asset.USDT, "20");
		Long sellOrderId = place(seller, OrderSide.SELL, "1", "20");
		buyOneByOne(buyer, 20);

		TradePageResult page = tradeService.getTrades(seller, sellOrderId, null);

		assertThat(page.trades()).hasSize(20);
		assertThat(page.nextCursor()).isNull();
	}

	@Test
	void getRecentTrades_returnsEveryonesTradesNewestFirst() {
		Long alice = createUser("alice", Asset.USDT, "1000");
		Long bob = createUser("bob", Asset.USDT, "1000");
		Long carol = createUser("carol", Asset.BTC, "3");
		place(carol, OrderSide.SELL, "100", "1");
		place(alice, OrderSide.BUY, "100", "1");
		place(carol, OrderSide.SELL, "103", "1");
		place(bob, OrderSide.BUY, "103", "1");
		place(alice, OrderSide.BUY, "99", "1");
		place(carol, OrderSide.SELL, "99", "0.5");

		assertThat(summaries(tradeService.getRecentTrades(Market.BTC_USDT)))
			.containsExactly("99 x 0.5", "103 x 1", "100 x 1");
	}

	@Test
	void getRecentTrades_returnsOnlyLatestTwenty() {
		Long seller = createUser("seller", Asset.BTC, "21");
		Long buyer = createUser("buyer", Asset.USDT, "21");
		place(seller, OrderSide.SELL, "1", "21");
		buyOneByOne(buyer, 21);

		assertThat(tradeService.getRecentTrades(Market.BTC_USDT)).extracting(TradeResult::tradeId)
			.containsExactlyElementsOf(findAllTradeIdsNewestFirst().subList(0, 20));
	}

	// 아직 마켓이 하나뿐이라 다른 마켓의 거래는 DB에서 직접 바꿔 만든다.
	@Test
	void getRecentTrades_excludesOtherMarkets() {
		Long seller = createUser("seller", Asset.BTC, "1");
		Long buyer = createUser("buyer", Asset.USDT, "1");
		place(seller, OrderSide.SELL, "1", "1");
		buyOneByOne(buyer, 1);
		jdbcTemplate.update("UPDATE trades SET market = 'ETH_USDT'");

		assertThat(tradeService.getRecentTrades(Market.BTC_USDT)).isEmpty();
	}

	private void assertOrderNotFound(Long userId, Long orderId) {
		assertThatThrownBy(() -> tradeService.getTrades(userId, orderId, null))
			.isInstanceOfSatisfying(BusinessException.class,
				e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.ORDER_NOT_FOUND));
	}

	private List<String> summaries(TradePageResult page) {
		return summaries(page.trades());
	}

	private List<String> summaries(List<TradeResult> trades) {
		return trades.stream()
			.map(trade -> plain(trade.price()) + " x " + plain(trade.quantity()))
			.toList();
	}

	private String plain(BigDecimal number) {
		return number.stripTrailingZeros().toPlainString();
	}

	private List<Long> tradeIds(TradePageResult page) {
		return page.trades().stream().map(TradeResult::tradeId).toList();
	}

	private List<Long> findAllTradeIdsNewestFirst() {
		return tradeRepository.findAll().stream().map(Trade::getId).sorted(Comparator.reverseOrder()).toList();
	}

	private void buyOneByOne(Long buyerId, int count) {
		for (int i = 0; i < count; i++) {
			place(buyerId, OrderSide.BUY, "1", "1");
		}
	}

	private Long createUser(String name, Asset asset, String amount) {
		Long userId = userRepository.save(User.create(name + "@example.com", "hash")).getId();
		accountService.deposit(userId, asset, new BigDecimal(amount));
		return userId;
	}

	private Long place(Long userId, OrderSide side, String price, String quantity) {
		return orderService.place(
			userId, Market.BTC_USDT, side, new BigDecimal(price), new BigDecimal(quantity)).orderId();
	}
}
