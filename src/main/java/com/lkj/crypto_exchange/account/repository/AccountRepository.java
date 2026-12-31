package com.lkj.crypto_exchange.account.repository;

import com.lkj.crypto_exchange.account.entity.Account;
import com.lkj.crypto_exchange.asset.Asset;
import jakarta.persistence.LockModeType;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AccountRepository extends JpaRepository<Account, Long> {

	List<Account> findAllByUserId(Long userId);

	Optional<Account> findByUserIdAndAsset(Long userId, Asset asset);

	@Query("select a.id from Account a where a.userId = :userId and a.asset = :asset")
	Optional<Long> findIdByUserIdAndAsset(@Param("userId") Long userId, @Param("asset") Asset asset);

	/**
	 * 트랜잭션 도중 다른 요청이 만든 계좌는 일반 조회로는 보이지 않아 잠금 조회로 최신 값을 읽는다.
	 * INSERT IGNORE가 이미 공유 잠금을 잡고 있어서, 여기서 배타 잠금을 요구하면 동시 요청끼리 교착이 생긴다.
	 */
	@Query(value = "SELECT id FROM accounts WHERE user_id = :userId AND asset = :asset FOR SHARE", nativeQuery = true)
	Optional<Long> findIdByUserIdAndAssetForShare(@Param("userId") Long userId, @Param("asset") String asset);

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select a from Account a where a.userId = :userId and a.asset = :asset")
	Optional<Account> findByUserIdAndAssetForUpdate(@Param("userId") Long userId, @Param("asset") Asset asset);

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select a from Account a where a.id in :ids order by a.id asc")
	List<Account> findAllByIdInForUpdateOrderByIdAsc(@Param("ids") Collection<Long> ids);

	@Modifying
	@Query(
		value = "INSERT IGNORE INTO accounts (user_id, asset, available, locked) VALUES (:userId, :asset, 0.00000000, 0.00000000)",
		nativeQuery = true
	)
	void insertIgnoreIfAbsent(@Param("userId") Long userId, @Param("asset") String asset);
}
