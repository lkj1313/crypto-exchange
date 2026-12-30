-- 같은 주문·체결이 같은 계좌에 같은 종류의 기록을 두 번 남기지 못하게 한다.
-- 원장 저장이 거부되면 같은 트랜잭션의 잔고 변경도 함께 롤백된다.
-- 입금(FAUCET)은 ref_id가 NULL이라 여러 번 할 수 있다.
-- 새 유니크 키가 (ref_type, ref_id)로 시작하므로 기존 idx_ledger_ref를 대신한다.
ALTER TABLE ledger_entries
    ADD UNIQUE KEY uk_ledger_ref_account_type (ref_type, ref_id, account_id, entry_type),
    DROP INDEX idx_ledger_ref;
