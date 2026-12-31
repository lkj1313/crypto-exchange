package com.lkj.crypto_exchange.order.web;

import com.lkj.crypto_exchange.order.service.OrderService.OrderPageResult;
import java.util.List;

public record OrderPageResponse(List<OrderResponse> orders, Long nextCursor) {

	public static OrderPageResponse from(OrderPageResult result) {
		return new OrderPageResponse(
			result.orders().stream().map(OrderResponse::from).toList(),
			result.nextCursor()
		);
	}
}
