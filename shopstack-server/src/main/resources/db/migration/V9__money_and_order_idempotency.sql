-- Money is stored as exact decimal, never as binary floating point. V1 is kept
-- byte-for-byte unchanged to preserve Flyway checksums on already-migrated
-- installations; this migration is the canonical fix and leaves a fresh install
-- with the same final schema. DECIMAL(19,2) matches the Java BigDecimal mapping.
UPDATE products SET price = 0.00 WHERE price IS NULL OR price < 0;
UPDATE cart_items SET price = 0.00 WHERE price IS NULL OR price < 0;

ALTER TABLE products
    MODIFY COLUMN price DECIMAL(19,2) NOT NULL DEFAULT 0.00,
    ADD CONSTRAINT chk_products_price_non_negative CHECK (price >= 0);

ALTER TABLE cart_items
    MODIFY COLUMN price DECIMAL(19,2) NOT NULL DEFAULT 0.00,
    ADD CONSTRAINT chk_cart_items_price_non_negative CHECK (price >= 0);

-- Order creation idempotency: a retried POST with the same client key returns
-- the original order (and never charges stock twice). The key is scoped to the
-- user so two browsers that happen to generate the same value stay independent.
ALTER TABLE orders
    ADD COLUMN idempotency_key VARCHAR(255) NULL,
    ADD COLUMN stock_restored_at DATETIME(6) NULL,
    ADD CONSTRAINT uk_orders_user_idempotency UNIQUE (user_id, idempotency_key);

CREATE INDEX idx_orders_stock_restored ON orders(stock_restored_at);
