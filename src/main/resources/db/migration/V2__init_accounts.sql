CREATE TABLE accounts (
    id        BIGINT AUTO_INCREMENT PRIMARY KEY,
    user_id   BIGINT         NOT NULL,
    asset     VARCHAR(16)    NOT NULL,
    available DECIMAL(24, 8) NOT NULL DEFAULT 0.00000000,
    locked    DECIMAL(24, 8) NOT NULL DEFAULT 0.00000000,
    UNIQUE KEY uk_accounts_user_asset (user_id, asset),
    CONSTRAINT chk_accounts_non_negative CHECK (available >= 0 AND locked >= 0),
    CONSTRAINT fk_accounts_user FOREIGN KEY (user_id) REFERENCES users(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE ledger_entries (
    id              BIGINT AUTO_INCREMENT PRIMARY KEY,
    account_id      BIGINT         NOT NULL,
    delta_available DECIMAL(24, 8) NOT NULL,
    delta_locked    DECIMAL(24, 8) NOT NULL,
    entry_type      VARCHAR(24)    NOT NULL,
    ref_type        VARCHAR(24)    NOT NULL,
    ref_id          BIGINT         NULL,
    created_at      DATETIME(6)    NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    INDEX idx_ledger_account_id (account_id, id),
    INDEX idx_ledger_ref (ref_type, ref_id),
    CONSTRAINT chk_ledger_entry_type CHECK (
        entry_type IN ('DEPOSIT', 'ORDER_LOCK', 'ORDER_UNLOCK', 'TRADE_SETTLE', 'PRICE_REFUND')
    ),
    CONSTRAINT chk_ledger_ref_type CHECK (
        ref_type IN ('FAUCET', 'ORDER', 'TRADE')
    ),
    CONSTRAINT fk_ledger_account FOREIGN KEY (account_id) REFERENCES accounts(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
