-- 사는 주문 하나와 파는 주문 하나가 거래된 기록. 한 번 저장하면 바꾸지 않는다.
CREATE TABLE trades (
    id            BIGINT AUTO_INCREMENT PRIMARY KEY,
    market        VARCHAR(16)    NOT NULL,
    buy_order_id  BIGINT         NOT NULL,
    sell_order_id BIGINT         NOT NULL,
    price         DECIMAL(24, 8) NOT NULL,
    quantity      DECIMAL(24, 8) NOT NULL,
    created_at    DATETIME(6)    NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    INDEX idx_trades_buy_order (buy_order_id),
    INDEX idx_trades_sell_order (sell_order_id),
    CONSTRAINT chk_trades_positive CHECK (price > 0 AND quantity > 0),
    CONSTRAINT fk_trades_buy_order FOREIGN KEY (buy_order_id) REFERENCES orders(id),
    CONSTRAINT fk_trades_sell_order FOREIGN KEY (sell_order_id) REFERENCES orders(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
