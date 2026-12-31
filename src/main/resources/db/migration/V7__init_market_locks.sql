-- 한 마켓의 주문과 취소를 한 번에 하나씩 처리하기 위해 잠그는 행. 마켓을 추가하면 여기에도 행을 넣어야 한다.
CREATE TABLE market_locks (
    market VARCHAR(16) PRIMARY KEY
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

INSERT INTO market_locks (market) VALUES ('BTC_USDT');
