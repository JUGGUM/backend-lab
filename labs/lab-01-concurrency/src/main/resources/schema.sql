CREATE TABLE IF NOT EXISTS voucher_stock (
    id BIGINT PRIMARY KEY,
    remaining INTEGER NOT NULL CHECK (remaining >= 0),
    version BIGINT NOT NULL DEFAULT 0
);

CREATE TABLE IF NOT EXISTS voucher_issue (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    stock_id BIGINT NOT NULL REFERENCES voucher_stock(id)
);

INSERT INTO voucher_stock (id, remaining) VALUES (1, 100)
ON CONFLICT (id) DO NOTHING;
