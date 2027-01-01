package com.lkj.crypto_exchange.order.service;

import com.lkj.crypto_exchange.market.Market;
import com.lkj.crypto_exchange.order.repository.OrderRepository;
import com.lkj.crypto_exchange.order.repository.PriceLevel;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class OrderBookService {

	private static final Limit LEVEL_LIMIT = Limit.of(10);

	private final OrderRepository orderRepository;

	/**
	 * 기다리는 주문을 가격별로 묶어, 파는 쪽은 싼 가격부터 사는 쪽은 비싼 가격부터 10개씩 보여준다.
	 * 두 번 나눠 읽는 사이에 거래가 일어나도 같은 순간의 모습이 나오도록 한 트랜잭션에서 읽는다.
	 */
	@Transactional(readOnly = true)
	public OrderBookResult getOrderBook(Market market) {
		return new OrderBookResult(
			orderRepository.findSellLevels(market, LEVEL_LIMIT),
			orderRepository.findBuyLevels(market, LEVEL_LIMIT)
		);
	}

	public record OrderBookResult(List<PriceLevel> sells, List<PriceLevel> buys) {
	}
}
