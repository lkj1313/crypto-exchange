package com.lkj.crypto_exchange.order.service;

import com.lkj.crypto_exchange.account.service.AccountService;
import com.lkj.crypto_exchange.common.error.BusinessException;
import com.lkj.crypto_exchange.common.error.ErrorCode;
import com.lkj.crypto_exchange.market.Market;
import com.lkj.crypto_exchange.order.entity.Order;
import com.lkj.crypto_exchange.order.entity.OrderSide;
import com.lkj.crypto_exchange.order.entity.OrderStatus;
import com.lkj.crypto_exchange.order.repository.OrderRepository;
import java.math.BigDecimal;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class OrderService {

	private final OrderRepository orderRepository;
	private final AccountService accountService;

	/**
	 * 원장에 주문 번호를 남겨야 하므로 주문을 먼저 저장하고 잔고를 묶는다.
	 * 잔고가 부족하면 같은 트랜잭션에서 저장한 주문도 함께 롤백된다.
	 */
	@Transactional
	public OrderResult place(Long userId, Market market, OrderSide side, BigDecimal price, BigDecimal quantity) {
		Order order = orderRepository.save(Order.place(userId, market, side, price, quantity));
		accountService.lock(userId, order.getLockedAsset(), order.getLockedAmount(), order.getId());
		return OrderResult.from(order);
	}

	/**
	 * 주문을 잠근 채로 상태를 확인하므로 동시에 여러 번 취소해도 한 번만 처리된다.
	 * 남의 주문은 있다는 사실도 알리지 않도록 없는 주문과 똑같이 응답한다.
	 */
	@Transactional
	public OrderResult cancel(Long userId, Long orderId) {
		Order order = orderRepository.findByIdAndUserIdForUpdate(orderId, userId)
			.orElseThrow(() -> new BusinessException(ErrorCode.ORDER_NOT_FOUND));
		order.cancel();
		accountService.unlock(userId, order.getLockedAsset(), order.getLockedAmount(), order.getId());
		return OrderResult.from(order);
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
