package com.lkj.crypto_exchange.trade.repository;

import com.lkj.crypto_exchange.trade.entity.Trade;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TradeRepository extends JpaRepository<Trade, Long> {
}
