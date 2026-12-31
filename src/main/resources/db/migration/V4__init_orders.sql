-- order는 SQL 예약어라 테이블 이름은 orders로 한다.
CREATE TABLE orders (
    id                 BIGINT AUTO_INCREMENT PRIMARY KEY,
    user_id            BIGINT         NOT NULL,
    market             VARCHAR(16)    NOT NULL,
    side               VARCHAR(8)     NOT NULL,
    price              DECIMAL(24, 8) NOT NULL,
    quantity           DECIMAL(24, 8) NOT NULL,
    remaining_quantity DECIMAL(24, 8) NOT NULL,
    status             VARCHAR(16)    NOT NULL,
    created_at         DATETIME(6)    NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    INDEX idx_orders_user_id (user_id, id),
    CONSTRAINT chk_orders_side CHECK (side IN ('BUY', 'SELL')),
    CONSTRAINT chk_orders_status CHECK (status IN ('OPEN', 'FILLED', 'CANCELED')),
    CONSTRAINT chk_orders_price CHECK (price > 0),
    CONSTRAINT chk_orders_quantity CHECK (
        quantity > 0 AND remaining_quantity >= 0 AND remaining_quantity <= quantity
    ),
    CONSTRAINT fk_orders_user FOREIGN KEY (user_id) REFERENCES users(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
