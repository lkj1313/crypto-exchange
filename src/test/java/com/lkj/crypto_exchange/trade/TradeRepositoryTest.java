package com.lkj.crypto_exchange.trade;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.lkj.crypto_exchange.auth.entity.User;
import com.lkj.crypto_exchange.auth.repository.RefreshTokenRepository;
import com.lkj.crypto_exchange.auth.repository.UserRepository;
import com.lkj.crypto_exchange.market.Market;
import com.lkj.crypto_exchange.order.entity.Order;
import com.lkj.crypto_exchange.order.entity.OrderSide;
import com.lkj.crypto_exchange.order.repository.OrderRepository;
import com.lkj.crypto_exchange.trade.entity.Trade;
import com.lkj.crypto_exchange.trade.repository.TradeRepository;
import java.math.BigDecimal;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.context.ActiveProfiles;

@SpringBootTest
@ActiveProfiles("test")
class TradeRepositoryTest {

	@Autowired
	private TradeRepository tradeRepository;

	@Autowired
	private OrderRepository orderRepository;

	@Autowired
	private RefreshTokenRepository refreshTokenRepository;

	@Autowired
	private UserRepository userRepository;

	// 체결이 남아 있으면 다른 테스트가 orders를 지울 때 FK 오류가 나므로 끝난 뒤에도 비운다.
	@BeforeEach
	@AfterEach
	void cleanUp() {
		tradeRepository.deleteAllInBatch();
		orderRepository.deleteAllInBatch();
		refreshTokenRepository.deleteAllInBatch();
		userRepository.deleteAllInBatch();
	}

	@Test
	void save_assignsIdAndReadsBackSameTrade() {
		Long buyOrderId = saveOrder("buyer@example.com", OrderSide.BUY, "102", "1");
		Long sellOrderId = saveOrder("carol@example.com", OrderSide.SELL, "100", "0.4");

		Long tradeId = saveTrade(buyOrderId, sellOrderId, "100", "0.4").getId();

		Trade found = tradeRepository.findById(tradeId).orElseThrow();
		assertThat(found.getMarket()).isEqualTo(Market.BTC_USDT);
		assertThat(found.getBuyOrderId()).isEqualTo(buyOrderId);
		assertThat(found.getSellOrderId()).isEqualTo(sellOrderId);
		assertThat(found.getPrice()).isEqualByComparingTo("100");
		assertThat(found.getQuantity()).isEqualByComparingTo("0.4");
		assertThat(found.getCreatedAt()).isNotNull();
	}

	@Test
	void save_oneOrderCanHaveSeveralTrades() {
		Long buyOrderId = saveOrder("buyer@example.com", OrderSide.BUY, "102", "1");
		Long carolOrderId = saveOrder("carol@example.com", OrderSide.SELL, "100", "0.4");
		Long bobOrderId = saveOrder("bob@example.com", OrderSide.SELL, "101", "0.5");

		saveTrade(buyOrderId, carolOrderId, "100", "0.4");
		saveTrade(buyOrderId, bobOrderId, "101", "0.5");

		assertThat(tradeRepository.findAll())
			.hasSize(2)
			.allSatisfy(trade -> assertThat(trade.getBuyOrderId()).isEqualTo(buyOrderId))
			.extracting(Trade::getSellOrderId)
			.containsExactlyInAnyOrder(carolOrderId, bobOrderId);
	}

	@Test
	void save_unknownOrder_isRejected() {
		Long buyOrderId = saveOrder("buyer@example.com", OrderSide.BUY, "102", "1");

		assertThatThrownBy(() -> saveTrade(buyOrderId, buyOrderId + 1, "100", "0.4"))
			.isInstanceOf(DataIntegrityViolationException.class);
	}

	private Long saveOrder(String email, OrderSide side, String price, String quantity) {
		Long userId = userRepository.save(User.create(email, "hash")).getId();
		return orderRepository.save(Order.place(
			userId, Market.BTC_USDT, side, new BigDecimal(price), new BigDecimal(quantity))).getId();
	}

	private Trade saveTrade(Long buyOrderId, Long sellOrderId, String price, String quantity) {
		return tradeRepository.save(Trade.of(
			Market.BTC_USDT, buyOrderId, sellOrderId, new BigDecimal(price), new BigDecimal(quantity)));
	}
}
