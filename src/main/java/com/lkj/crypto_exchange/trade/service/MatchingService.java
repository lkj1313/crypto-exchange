package com.lkj.crypto_exchange.trade.service;

import com.lkj.crypto_exchange.account.service.AccountService;
import com.lkj.crypto_exchange.account.service.TradeSettlementCommand;
import com.lkj.crypto_exchange.market.Market;
import com.lkj.crypto_exchange.order.entity.Order;
import com.lkj.crypto_exchange.order.entity.OrderSide;
import com.lkj.crypto_exchange.order.entity.OrderStatus;
import com.lkj.crypto_exchange.order.repository.OrderRepository;
import com.lkj.crypto_exchange.trade.entity.Trade;
import com.lkj.crypto_exchange.trade.repository.TradeRepository;
import java.math.BigDecimal;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class MatchingService {

	private final OrderRepository orderRepository;
	private final TradeRepository tradeRepository;
	private final AccountService accountService;

	/**
	 * 주문이 다 채워지거나 가격이 맞는 상대가 없을 때까지 거래한다.
	 * 마켓을 잠근 트랜잭션 안에서 불러야 하므로, 진행 중인 트랜잭션이 없으면 예외를 낸다.
	 */
	@Transactional(propagation = Propagation.MANDATORY)
	public void match(Order order) {
		while (order.getStatus() == OrderStatus.OPEN) {
			Optional<Order> counterOrder = findBestCounterOrder(order);
			if (counterOrder.isEmpty()) {
				return;
			}
			trade(order, counterOrder.get());
		}
	}

	private Optional<Order> findBestCounterOrder(Order order) {
		return order.getSide() == OrderSide.BUY
			? orderRepository.findBestSellOrderForUpdate(order.getMarket(), order.getPrice(), order.getUserId())
			: orderRepository.findBestBuyOrderForUpdate(order.getMarket(), order.getPrice(), order.getUserId());
	}

	/** 둘 중 적게 남은 수량만큼, 먼저 기다리던 주문의 가격으로 거래한다. */
	private void trade(Order incoming, Order waiting) {
		Order buyOrder = incoming.getSide() == OrderSide.BUY ? incoming : waiting;
		Order sellOrder = incoming.getSide() == OrderSide.BUY ? waiting : incoming;
		BigDecimal quantity = incoming.getRemainingQuantity().min(waiting.getRemainingQuantity());
		BigDecimal price = waiting.getPrice();
		Market market = incoming.getMarket();

		buyOrder.fill(quantity);
		sellOrder.fill(quantity);
		Trade trade = tradeRepository.save(
			Trade.of(market, buyOrder.getId(), sellOrder.getId(), price, quantity));
		accountService.settleTrade(new TradeSettlementCommand(
			trade.getId(),
			buyOrder.getUserId(),
			sellOrder.getUserId(),
			market.getBaseAsset(),
			market.getQuoteAsset(),
			price,
			buyOrder.getPrice(),
			quantity
		));
	}
}
