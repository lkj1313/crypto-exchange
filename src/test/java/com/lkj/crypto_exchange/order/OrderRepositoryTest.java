package com.lkj.crypto_exchange.order;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.lkj.crypto_exchange.auth.entity.User;
import com.lkj.crypto_exchange.auth.repository.RefreshTokenRepository;
import com.lkj.crypto_exchange.auth.repository.UserRepository;
import com.lkj.crypto_exchange.market.Market;
import com.lkj.crypto_exchange.order.entity.Order;
import com.lkj.crypto_exchange.order.entity.OrderSide;
import com.lkj.crypto_exchange.order.entity.OrderStatus;
import com.lkj.crypto_exchange.order.repository.OrderRepository;
import java.math.BigDecimal;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

@SpringBootTest
@ActiveProfiles("test")
class OrderRepositoryTest {

	@Autowired
	private OrderRepository orderRepository;

	@Autowired
	private RefreshTokenRepository refreshTokenRepository;

	@Autowired
	private UserRepository userRepository;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	// 주문이 남아 있으면 다른 테스트가 users를 지울 때 FK 오류가 나므로 끝난 뒤에도 비운다.
	@BeforeEach
	@AfterEach
	void cleanUp() {
		orderRepository.deleteAllInBatch();
		refreshTokenRepository.deleteAllInBatch();
		userRepository.deleteAllInBatch();
	}

	@Test
	void save_assignsIdAndReadsBackSameOrder() {
		Long userId = createUser();

		Long orderId = saveOrder(userId).getId();

		assertThat(orderId).isNotNull();
		Order found = orderRepository.findById(orderId).orElseThrow();
		assertThat(found.getUserId()).isEqualTo(userId);
		assertThat(found.getMarket()).isEqualTo(Market.BTC_USDT);
		assertThat(found.getSide()).isEqualTo(OrderSide.BUY);
		assertThat(found.getPrice()).isEqualByComparingTo("100.12");
		assertThat(found.getQuantity()).isEqualByComparingTo("1.5");
		assertThat(found.getRemainingQuantity()).isEqualByComparingTo("1.5");
		assertThat(found.getStatus()).isEqualTo(OrderStatus.OPEN);
		assertThat(found.getCreatedAt()).isNotNull();
	}

	@Test
	void save_storesEnumsAsNames() {
		Long orderId = saveOrder(createUser()).getId();

		Map<String, Object> row = jdbcTemplate.queryForMap(
			"SELECT market, side, status FROM orders WHERE id = ?", orderId);

		assertThat(row)
			.containsEntry("market", "BTC_USDT")
			.containsEntry("side", "BUY")
			.containsEntry("status", "OPEN");
	}

	@Test
	void database_rejectsRemainingQuantityOutsideRange() {
		Long orderId = saveOrder(createUser()).getId();

		assertThatThrownBy(() -> updateRemainingQuantity(orderId, "1.6"))
			.isInstanceOf(DataAccessException.class)
			.hasMessageContaining("chk_orders_quantity");
		assertThatThrownBy(() -> updateRemainingQuantity(orderId, "-0.1"))
			.isInstanceOf(DataAccessException.class)
			.hasMessageContaining("chk_orders_quantity");
	}

	@Test
	void save_unknownUser_isRejected() {
		Long unknownUserId = createUser() + 1;

		assertThatThrownBy(() -> saveOrder(unknownUserId))
			.isInstanceOf(DataIntegrityViolationException.class);
	}

	private Long createUser() {
		return userRepository.save(User.create("trader@example.com", "hash")).getId();
	}

	private Order saveOrder(Long userId) {
		return orderRepository.save(Order.place(
			userId, Market.BTC_USDT, OrderSide.BUY, new BigDecimal("100.12"), new BigDecimal("1.5")));
	}

	private void updateRemainingQuantity(Long orderId, String remainingQuantity) {
		jdbcTemplate.update(
			"UPDATE orders SET remaining_quantity = ? WHERE id = ?", new BigDecimal(remainingQuantity), orderId);
	}
}
