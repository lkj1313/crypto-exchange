package com.lkj.crypto_exchange.order.web;

import com.lkj.crypto_exchange.market.Market;
import com.lkj.crypto_exchange.order.entity.OrderSide;
import com.lkj.crypto_exchange.order.entity.OrderStatus;
import com.lkj.crypto_exchange.order.service.OrderService.OrderResult;
import java.time.Instant;

public record OrderResponse(
	Long orderId,
	Market market,
	OrderSide side,
	String price,
	String quantity,
	String remainingQuantity,
	OrderStatus status,
	Instant createdAt
) {

	public static OrderResponse from(OrderResult result) {
		return new OrderResponse(
			result.orderId(),
			result.market(),
			result.side(),
			result.price().toPlainString(),
			result.quantity().toPlainString(),
			result.remainingQuantity().toPlainString(),
			result.status(),
			result.createdAt()
		);
	}
}
