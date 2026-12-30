package com.lkj.crypto_exchange.account.repository;

import com.lkj.crypto_exchange.account.entity.LedgerEntry;
import java.util.List;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface LedgerEntryRepository extends JpaRepository<LedgerEntry, Long> {

	List<LedgerEntry> findAllByAccountIdOrderByIdDesc(Long accountId);

	List<LedgerEntry> findByAccountIdAndIdLessThanOrderByIdDesc(Long accountId, Long cursor, Limit limit);

	@Query("""
		select new com.lkj.crypto_exchange.account.repository.LedgerSum(
			sum(l.deltaAvailable),
			sum(l.deltaLocked)
		)
		from LedgerEntry l
		where l.accountId = :accountId
		""")
	LedgerSum sumByAccountId(@Param("accountId") Long accountId);
}
