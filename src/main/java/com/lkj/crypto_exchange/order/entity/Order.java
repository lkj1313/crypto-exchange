package com.lkj.crypto_exchange.order.entity;

import com.lkj.crypto_exchange.account.entity.Account;
import com.lkj.crypto_exchange.asset.Asset;
import com.lkj.crypto_exchange.common.error.BusinessException;
import com.lkj.crypto_exchange.common.error.ErrorCode;
import com.lkj.crypto_exchange.market.Market;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Getter
@Entity
@Table(name = "orders")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Order {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "user_id", nullable = false, updatable = false)
	private Long userId;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, updatable = false, length = 16)
	private Market market;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, updatable = false, length = 8)
	private OrderSide side;

	@Column(nullable = false, updatable = false, precision = 24, scale = 8)
	private BigDecimal price;

	@Column(nullable = false, updatable = false, precision = 24, scale = 8)
	private BigDecimal quantity;

	@Column(name = "remaining_quantity", nullable = false, precision = 24, scale = 8)
	private BigDecimal remainingQuantity;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 16)
	private OrderStatus status;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	private Order(Long userId, Market market, OrderSide side, BigDecimal price, BigDecimal quantity) {
		this.userId = userId;
		this.market = market;
		this.side = side;
		this.price = price;
		this.quantity = quantity;
		this.remainingQuantity = quantity;
		this.status = OrderStatus.OPEN;
		this.createdAt = Instant.now();
	}

	public static Order place(Long userId, Market market, OrderSide side, BigDecimal price, BigDecimal quantity) {
		market.validatePrice(price);
		market.validateQuantity(quantity);
		return new Order(
			userId,
			market,
			side,
			price.setScale(Account.AMOUNT_SCALE, RoundingMode.UNNECESSARY),
			quantity.setScale(Account.AMOUNT_SCALE, RoundingMode.UNNECESSARY)
		);
	}

	/** 체결된 만큼 남은 수량을 줄인다. 다 채워지면 주문이 끝난다. */
	public void fill(BigDecimal filledQuantity) {
		if (status != OrderStatus.OPEN) {
			throw new IllegalStateException("체결할 수 없는 주문입니다. orderId=" + id + ", status=" + status);
		}
		if (filledQuantity.signum() <= 0 || filledQuantity.compareTo(remainingQuantity) > 0) {
			throw new IllegalStateException(
				"체결 수량이 올바르지 않습니다. orderId=" + id
					+ ", filled=" + filledQuantity + ", remaining=" + remainingQuantity
			);
		}
		this.remainingQuantity = remainingQuantity.subtract(filledQuantity);
		if (remainingQuantity.signum() == 0) {
			this.status = OrderStatus.FILLED;
		}
	}

	/** 남은 수량은 그대로 둔다. 취소될 때 얼마나 체결되지 않았는지 알 수 있어야 하기 때문이다. */
	public void cancel() {
		if (status != OrderStatus.OPEN) {
			throw new BusinessException(ErrorCode.ORDER_NOT_OPEN);
		}
		this.status = OrderStatus.CANCELED;
	}

	/** 이 주문 때문에 묶어 둘 자산. 살 때는 낼 돈(결제 자산), 팔 때는 팔 물건(기준 자산)이다. */
	public Asset getLockedAsset() {
		return side == OrderSide.BUY ? market.getQuoteAsset() : market.getBaseAsset();
	}

	/** 아직 체결되지 않은 수량만큼 묶여 있어야 하는 금액. */
	public BigDecimal getLockedAmount() {
		return side == OrderSide.BUY ? price.multiply(remainingQuantity) : remainingQuantity;
	}
}
