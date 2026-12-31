package com.lkj.crypto_exchange.order.service;

import com.lkj.crypto_exchange.account.service.AccountService;
import com.lkj.crypto_exchange.common.error.BusinessException;
import com.lkj.crypto_exchange.common.error.ErrorCode;
import com.lkj.crypto_exchange.market.Market;
import com.lkj.crypto_exchange.market.MarketLockRepository;
import com.lkj.crypto_exchange.order.entity.Order;
import com.lkj.crypto_exchange.order.entity.OrderSide;
import com.lkj.crypto_exchange.order.entity.OrderStatus;
import com.lkj.crypto_exchange.order.repository.OrderRepository;
import com.lkj.crypto_exchange.trade.service.MatchingService;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class OrderService {

	private static final int ORDER_PAGE_SIZE = 20;

	private final OrderRepository orderRepository;
	private final AccountService accountService;
	private final MarketLockRepository marketLockRepository;
	private final MatchingService matchingService;

	/**
	 * 원장에 주문 번호를 남겨야 하므로 주문을 먼저 저장하고 잔고를 묶은 뒤, 가격이 맞는 상대와 바로 거래한다.
	 * 잔고가 부족하면 같은 트랜잭션에서 저장한 주문도 함께 롤백된다.
	 */
	@Transactional
	public OrderResult place(Long userId, Market market, OrderSide side, BigDecimal price, BigDecimal quantity) {
		Order order = Order.place(userId, market, side, price, quantity);
		lockMarket(market);
		orderRepository.save(order);
		accountService.lock(userId, order.getLockedAsset(), order.getLockedAmount(), order.getId());
		matchingService.match(order);
		return OrderResult.from(order);
	}

	/**
	 * 마켓과 주문을 잠근 채로 상태를 확인하므로 동시에 여러 번 취소해도 한 번만 처리된다.
	 * 남의 주문은 있다는 사실도 알리지 않도록 없는 주문과 똑같이 응답한다.
	 */
	@Transactional
	public OrderResult cancel(Long userId, Long orderId) {
		Market market = orderRepository.findMarketByIdAndUserId(orderId, userId)
			.orElseThrow(() -> new BusinessException(ErrorCode.ORDER_NOT_FOUND));
		lockMarket(market);
		Order order = orderRepository.findByIdAndUserIdForUpdate(orderId, userId)
			.orElseThrow(() -> new BusinessException(ErrorCode.ORDER_NOT_FOUND));
		order.cancel();
		accountService.unlock(userId, order.getLockedAsset(), order.getLockedAmount(), order.getId());
		return OrderResult.from(order);
	}

	/** cursor보다 먼저 넣은 내 주문을 최근 순으로 조회한다. 첫 조회는 cursor에 null을 넘긴다. */
	@Transactional(readOnly = true)
	public OrderPageResult getOrders(Long userId, Long cursor) {
		long before = cursor == null ? Long.MAX_VALUE : cursor;
		// 다음 페이지가 있는지 알기 위해 하나 더 가져온다.
		List<Order> found = orderRepository.findByUserIdAndIdLessThanOrderByIdDesc(
			userId, before, Limit.of(ORDER_PAGE_SIZE + 1));

		boolean hasNext = found.size() > ORDER_PAGE_SIZE;
		List<Order> orders = hasNext ? found.subList(0, ORDER_PAGE_SIZE) : found;
		Long nextCursor = hasNext ? orders.getLast().getId() : null;
		return new OrderPageResult(orders.stream().map(OrderResult::from).toList(), nextCursor);
	}

	/**
	 * 같은 마켓의 주문과 취소를 한 번에 하나씩 처리한다. 다른 행보다 먼저 잠가야 서로를 기다리는 교착이 생기지 않는다.
	 */
	private void lockMarket(Market market) {
		marketLockRepository.findByMarketForUpdate(market)
			.orElseThrow(() -> new IllegalStateException("마켓 잠금 행이 없습니다. market=" + market));
	}

	public record OrderPageResult(List<OrderResult> orders, Long nextCursor) {
	}

	public record OrderResult(
		Long orderId,
		Market market,
		OrderSide side,
		BigDecimal price,
		BigDecimal quantity,
		BigDecimal remainingQuantity,
		OrderStatus status,
		Instant createdAt
	) {

		static OrderResult from(Order order) {
			return new OrderResult(
				order.getId(),
				order.getMarket(),
				order.getSide(),
				order.getPrice(),
				order.getQuantity(),
				order.getRemainingQuantity(),
				order.getStatus(),
				order.getCreatedAt()
			);
		}
	}
}
