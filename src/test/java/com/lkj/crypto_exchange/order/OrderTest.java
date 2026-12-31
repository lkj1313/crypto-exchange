package com.lkj.crypto_exchange.order;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.lkj.crypto_exchange.common.error.BusinessException;
import com.lkj.crypto_exchange.market.Market;
import com.lkj.crypto_exchange.order.entity.Order;
import com.lkj.crypto_exchange.order.entity.OrderSide;
import com.lkj.crypto_exchange.order.entity.OrderStatus;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class OrderTest {

	@Test
	void place_startsOpenWithWholeQuantityRemaining() {
		Order order = place("100.12", "0.5");

		assertThat(order.getStatus()).isEqualTo(OrderStatus.OPEN);
		assertThat(order.getPrice()).isEqualByComparingTo("100.12");
		assertThat(order.getQuantity()).isEqualByComparingTo("0.5");
		assertThat(order.getRemainingQuantity()).isEqualByComparingTo("0.5");
	}

	@Test
	void place_priceBeyondMarketScale_isRejected() {
		assertThatThrownBy(() -> place("100.123", "1"))
			.isInstanceOf(BusinessException.class)
			.hasMessage("가격은 소수점 2자리까지 입력할 수 있습니다.");
	}

	@Test
	void place_quantityBeyondMarketScale_isRejected() {
		assertThatThrownBy(() -> place("100", "0.0000001"))
			.isInstanceOf(BusinessException.class)
			.hasMessage("수량은 소수점 6자리까지 입력할 수 있습니다.");
	}

	@Test
	void fill_reducesRemainingAndFinishesWhenFull() {
		Order order = place("102", "1");

		order.fill(new BigDecimal("0.4"));
		assertRemaining(order, "0.6", OrderStatus.OPEN);
		order.fill(new BigDecimal("0.5"));
		assertRemaining(order, "0.1", OrderStatus.OPEN);
		order.fill(new BigDecimal("0.1"));
		assertRemaining(order, "0", OrderStatus.FILLED);

		assertThat(order.getQuantity()).isEqualByComparingTo("1");
	}

	@Test
	void fill_reducesLockedAmountToo() {
		Order order = place("102", "1");

		order.fill(new BigDecimal("0.4"));

		assertThat(order.getLockedAmount()).isEqualByComparingTo("61.2");
	}

	@ParameterizedTest
	@ValueSource(strings = {"1.000001", "0", "-0.1"})
	void fill_invalidQuantity_isRejectedAndChangesNothing(String quantity) {
		Order order = place("102", "1");

		assertThatThrownBy(() -> order.fill(new BigDecimal(quantity))).isInstanceOf(IllegalStateException.class);

		assertRemaining(order, "1", OrderStatus.OPEN);
	}

	@Test
	void fill_finishedOrder_isRejected() {
		Order filled = place("102", "1");
		filled.fill(BigDecimal.ONE);
		Order canceled = place("102", "1");
		canceled.cancel();

		assertThatThrownBy(() -> filled.fill(BigDecimal.ONE)).isInstanceOf(IllegalStateException.class);
		assertThatThrownBy(() -> canceled.fill(BigDecimal.ONE)).isInstanceOf(IllegalStateException.class);

		assertRemaining(canceled, "1", OrderStatus.CANCELED);
	}

	private void assertRemaining(Order order, String remaining, OrderStatus status) {
		assertThat(order.getRemainingQuantity()).isEqualByComparingTo(remaining);
		assertThat(order.getStatus()).isEqualTo(status);
	}

	private Order place(String price, String quantity) {
		return Order.place(1L, Market.BTC_USDT, OrderSide.BUY, new BigDecimal(price), new BigDecimal(quantity));
	}
}
