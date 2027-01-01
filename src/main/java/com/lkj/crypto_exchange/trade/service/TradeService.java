package com.lkj.crypto_exchange.trade.service;

import com.lkj.crypto_exchange.common.error.BusinessException;
import com.lkj.crypto_exchange.common.error.ErrorCode;
import com.lkj.crypto_exchange.market.Market;
import com.lkj.crypto_exchange.order.entity.Order;
import com.lkj.crypto_exchange.order.entity.OrderSide;
import com.lkj.crypto_exchange.order.repository.OrderRepository;
import com.lkj.crypto_exchange.trade.entity.Trade;
import com.lkj.crypto_exchange.trade.repository.TradeRepository;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class TradeService {

	private static final int TRADE_PAGE_SIZE = 20;
	private static final Limit RECENT_TRADE_LIMIT = Limit.of(20);

	private final OrderRepository orderRepository;
	private final TradeRepository tradeRepository;

	/**
	 * 내 주문 하나가 거래된 내역을 최근 순으로 조회한다. 첫 조회는 cursor에 null을 넘긴다.
	 * 남의 주문은 있다는 사실도 알리지 않도록 없는 주문과 똑같이 응답한다.
	 */
	@Transactional(readOnly = true)
	public TradePageResult getTrades(Long userId, Long orderId, Long cursor) {
		Order order = orderRepository.findByIdAndUserId(orderId, userId)
			.orElseThrow(() -> new BusinessException(ErrorCode.ORDER_NOT_FOUND));

		long before = cursor == null ? Long.MAX_VALUE : cursor;
		// 다음 페이지가 있는지 알기 위해 하나 더 가져온다.
		List<Trade> found = findTrades(order, before, Limit.of(TRADE_PAGE_SIZE + 1));

		boolean hasNext = found.size() > TRADE_PAGE_SIZE;
		List<Trade> trades = hasNext ? found.subList(0, TRADE_PAGE_SIZE) : found;
		Long nextCursor = hasNext ? trades.getLast().getId() : null;
		return new TradePageResult(trades.stream().map(TradeResult::from).toList(), nextCursor);
	}

	/** 누구의 거래인지와 상관없이 그 마켓의 최근 거래를 보여준다. 맨 앞의 가격이 현재가다. */
	@Transactional(readOnly = true)
	public List<TradeResult> getRecentTrades(Market market) {
		return tradeRepository.findByMarketOrderByIdDesc(market, RECENT_TRADE_LIMIT).stream()
			.map(TradeResult::from)
			.toList();
	}

	private List<Trade> findTrades(Order order, long before, Limit limit) {
		return order.getSide() == OrderSide.BUY
			? tradeRepository.findByBuyOrderIdAndIdLessThanOrderByIdDesc(order.getId(), before, limit)
			: tradeRepository.findBySellOrderIdAndIdLessThanOrderByIdDesc(order.getId(), before, limit);
	}

	public record TradePageResult(List<TradeResult> trades, Long nextCursor) {
	}

	/** 상대방의 주문 번호는 남의 정보이므로 담지 않는다. */
	public record TradeResult(Long tradeId, BigDecimal price, BigDecimal quantity, Instant createdAt) {

		static TradeResult from(Trade trade) {
			return new TradeResult(trade.getId(), trade.getPrice(), trade.getQuantity(), trade.getCreatedAt());
		}
	}
}
