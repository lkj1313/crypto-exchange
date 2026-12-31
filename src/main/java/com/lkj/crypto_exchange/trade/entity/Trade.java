package com.lkj.crypto_exchange.trade.entity;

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

/**
 * 사는 주문 하나와 파는 주문 하나가 거래된 기록. 이미 일어난 일이므로 저장한 뒤에는 바꾸지 않는다.
 */
@Getter
@Entity
@Table(name = "trades")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Trade {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, updatable = false, length = 16)
	private Market market;

	@Column(name = "buy_order_id", nullable = false, updatable = false)
	private Long buyOrderId;

	@Column(name = "sell_order_id", nullable = false, updatable = false)
	private Long sellOrderId;

	@Column(nullable = false, updatable = false, precision = 24, scale = 8)
	private BigDecimal price;

	@Column(nullable = false, updatable = false, precision = 24, scale = 8)
	private BigDecimal quantity;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	private Trade(Market market, Long buyOrderId, Long sellOrderId, BigDecimal price, BigDecimal quantity) {
		this.market = market;
		this.buyOrderId = buyOrderId;
		this.sellOrderId = sellOrderId;
		this.price = price;
		this.quantity = quantity;
		this.createdAt = Instant.now();
	}

	public static Trade of(Market market, Long buyOrderId, Long sellOrderId, BigDecimal price, BigDecimal quantity) {
		market.validatePrice(price);
		market.validateQuantity(quantity);
		return new Trade(
			market,
			buyOrderId,
			sellOrderId,
			price.setScale(Account.AMOUNT_SCALE, RoundingMode.UNNECESSARY),
			quantity.setScale(Account.AMOUNT_SCALE, RoundingMode.UNNECESSARY)
		);
	}
}
