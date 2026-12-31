package com.lkj.crypto_exchange.market;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface MarketLockRepository extends JpaRepository<MarketLock, Market> {

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select m from MarketLock m where m.market = :market")
	Optional<MarketLock> findByMarketForUpdate(@Param("market") Market market);
}
