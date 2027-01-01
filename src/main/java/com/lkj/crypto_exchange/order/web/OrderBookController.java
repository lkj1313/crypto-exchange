package com.lkj.crypto_exchange.order.web;

import com.lkj.crypto_exchange.market.Market;
import com.lkj.crypto_exchange.order.service.OrderBookService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/markets/{market}/order-book")
@RequiredArgsConstructor
public class OrderBookController {

	private final OrderBookService orderBookService;

	@GetMapping
	public OrderBookResponse getOrderBook(@PathVariable Market market) {
		return OrderBookResponse.from(orderBookService.getOrderBook(market));
	}
}
