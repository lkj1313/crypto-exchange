package com.lkj.crypto_exchange.order.entity;

import com.lkj.crypto_exchange.account.entity.Account;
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
}
