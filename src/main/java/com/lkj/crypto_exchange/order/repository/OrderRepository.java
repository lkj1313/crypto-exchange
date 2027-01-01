package com.lkj.crypto_exchange.order.repository;

import com.lkj.crypto_exchange.market.Market;
import com.lkj.crypto_exchange.order.entity.Order;
import jakarta.persistence.LockModeType;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface OrderRepository extends JpaRepository<Order, Long> {

	List<Order> findByUserIdAndIdLessThanOrderByIdDesc(Long userId, Long cursor, Limit limit);

	Optional<Order> findByIdAndUserId(Long orderId, Long userId);

	@Query("select o.market from Order o where o.id = :orderId and o.userId = :userId")
	Optional<Market> findMarketByIdAndUserId(@Param("orderId") Long orderId, @Param("userId") Long userId);

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select o from Order o where o.id = :orderId and o.userId = :userId")
	Optional<Order> findByIdAndUserIdForUpdate(@Param("orderId") Long orderId, @Param("userId") Long userId);

	/** price 이하로 파는 남의 주문 중 가장 싼 것. 가격이 같으면 먼저 들어온 것을 고른다. */
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("""
		select o from Order o
		where o.market = :market
		  and o.side = SELL
		  and o.status = OPEN
		  and o.price <= :price
		  and o.userId <> :userId
		order by o.price asc, o.id asc
		limit 1
		""")
	Optional<Order> findBestSellOrderForUpdate(
		@Param("market") Market market,
		@Param("price") BigDecimal price,
		@Param("userId") Long userId
	);

	/** price 이상으로 사는 남의 주문 중 가장 비싼 것. 가격이 같으면 먼저 들어온 것을 고른다. */
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("""
		select o from Order o
		where o.market = :market
		  and o.side = BUY
		  and o.status = OPEN
		  and o.price >= :price
		  and o.userId <> :userId
		order by o.price desc, o.id asc
		limit 1
		""")
	Optional<Order> findBestBuyOrderForUpdate(
		@Param("market") Market market,
		@Param("price") BigDecimal price,
		@Param("userId") Long userId
	);

	/** 파는 주문을 가격별로 묶어 싼 가격부터 보여준다. */
	@Query("""
		select new com.lkj.crypto_exchange.order.repository.PriceLevel(o.price, sum(o.remainingQuantity))
		from Order o
		where o.market = :market
		  and o.side = SELL
		  and o.status = OPEN
		group by o.price
		order by o.price asc
		""")
	List<PriceLevel> findSellLevels(@Param("market") Market market, Limit limit);

	/** 사는 주문을 가격별로 묶어 비싼 가격부터 보여준다. */
	@Query("""
		select new com.lkj.crypto_exchange.order.repository.PriceLevel(o.price, sum(o.remainingQuantity))
		from Order o
		where o.market = :market
		  and o.side = BUY
		  and o.status = OPEN
		group by o.price
		order by o.price desc
		""")
	List<PriceLevel> findBuyLevels(@Param("market") Market market, Limit limit);
}
