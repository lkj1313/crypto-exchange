package com.lkj.crypto_exchange.trade.repository;

import com.lkj.crypto_exchange.market.Market;
import com.lkj.crypto_exchange.trade.entity.Trade;
import java.util.List;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TradeRepository extends JpaRepository<Trade, Long> {

	List<Trade> findByBuyOrderIdAndIdLessThanOrderByIdDesc(Long buyOrderId, Long cursor, Limit limit);

	List<Trade> findBySellOrderIdAndIdLessThanOrderByIdDesc(Long sellOrderId, Long cursor, Limit limit);

	List<Trade> findByMarketOrderByIdDesc(Market market, Limit limit);
}
