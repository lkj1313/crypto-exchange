-- 짝을 찾을 때 줄 세워진 순서대로 읽고 첫 주문에서 멈추기 위한 인덱스.
-- 순서가 맞는 인덱스가 없으면 후보를 모두 읽어 정렬하면서 거래하지 않을 주문까지 잠근다.
-- 파는 주문은 싼 것부터, 사는 주문은 비싼 것부터 찾으므로 가격 방향이 다른 두 개가 필요하다.
ALTER TABLE orders
    ADD INDEX idx_orders_price_asc (market, side, status, price, id),
    ADD INDEX idx_orders_price_desc (market, side, status, price DESC, id);
