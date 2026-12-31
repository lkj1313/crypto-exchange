package com.lkj.crypto_exchange.market;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 마켓마다 하나씩 있는 행. 이 행을 잠근 요청만 그 마켓의 주문을 넣거나 취소할 수 있다.
 */
@Getter
@Entity
@Table(name = "market_locks")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class MarketLock {

	@Id
	@Enumerated(EnumType.STRING)
	@Column(nullable = false, updatable = false, length = 16)
	private Market market;
}
