package com.lkj.crypto_exchange.order.web;

import com.lkj.crypto_exchange.market.Market;
import com.lkj.crypto_exchange.order.entity.OrderSide;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.math.BigDecimal;

public record PlaceOrderRequest(
	@NotNull(message = "마켓은 필수입니다.")
	Market market,

	@NotNull(message = "매수·매도 구분은 필수입니다.")
	OrderSide side,

	@NotNull(message = "가격은 필수입니다.")
	@Positive(message = "가격은 0보다 커야 합니다.")
	@DecimalMax(value = "1000000", message = "가격은 최대 1,000,000까지 입력할 수 있습니다.")
	BigDecimal price,

	@NotNull(message = "수량은 필수입니다.")
	@Positive(message = "수량은 0보다 커야 합니다.")
	@DecimalMax(value = "1000000", message = "수량은 최대 1,000,000까지 입력할 수 있습니다.")
	BigDecimal quantity
) {
}
