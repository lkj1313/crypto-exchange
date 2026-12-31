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

	private Order place(String price, String quantity) {
		return Order.place(1L, Market.BTC_USDT, OrderSide.BUY, new BigDecimal(price), new BigDecimal(quantity));
	}
}
