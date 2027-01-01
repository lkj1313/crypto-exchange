package com.lkj.crypto_exchange.order.web;

import com.lkj.crypto_exchange.order.service.OrderBookService.OrderBookResult;
import java.util.List;

public record OrderBookResponse(List<PriceLevelResponse> sells, List<PriceLevelResponse> buys) {

	public static OrderBookResponse from(OrderBookResult result) {
		return new OrderBookResponse(
			result.sells().stream().map(PriceLevelResponse::from).toList(),
			result.buys().stream().map(PriceLevelResponse::from).toList()
		);
	}
}
