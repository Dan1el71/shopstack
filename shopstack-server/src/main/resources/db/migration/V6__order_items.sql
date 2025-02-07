-- Server-side order aggregate: immutable line snapshots, monetary breakdown and
-- EUR as the only supported currency. Stock is added to products so checkout can
-- reserve units under a row lock.
ALTER TABLE products
    ADD COLUMN stock INT NOT NULL DEFAULT 0,
    ADD COLUMN version BIGINT NOT NULL DEFAULT 0,
    ADD CONSTRAINT chk_products_stock_non_negative CHECK (stock >= 0);

ALTER TABLE orders
    ADD COLUMN subtotal_amount DECIMAL(19,2) NOT NULL DEFAULT 0.00,
    ADD COLUMN tax_amount DECIMAL(19,2) NOT NULL DEFAULT 0.00,
    ADD COLUMN currency VARCHAR(3) NOT NULL DEFAULT 'EUR',
    ADD COLUMN version BIGINT NOT NULL DEFAULT 0,
    ADD CONSTRAINT chk_orders_currency_eur CHECK (currency = 'EUR');

ALTER TABLE payments
    ADD COLUMN currency VARCHAR(3) NOT NULL DEFAULT 'EUR',
    ADD CONSTRAINT chk_payments_currency_eur CHECK (currency = 'EUR');

CREATE TABLE order_items (
    id BIGINT NOT NULL AUTO_INCREMENT,
    created_at DATETIME,
    updated_at DATETIME,
    created_by VARCHAR(255),
    updated_by VARCHAR(255),
    order_id BIGINT NOT NULL,
    product_id BIGINT NOT NULL,
    product_name VARCHAR(255) NOT NULL,
    unit_price DECIMAL(19,2) NOT NULL,
    quantity INT NOT NULL,
    tax_amount DECIMAL(19,2) NOT NULL DEFAULT 0.00,
    line_subtotal DECIMAL(19,2) NOT NULL,
    line_total DECIMAL(19,2) NOT NULL,
    currency VARCHAR(3) NOT NULL DEFAULT 'EUR',
    PRIMARY KEY (id),
    KEY idx_order_items_order (order_id),
    KEY idx_order_items_product (product_id),
    CONSTRAINT fk_order_items_order FOREIGN KEY (order_id) REFERENCES orders (id) ON DELETE CASCADE,
    CONSTRAINT fk_order_items_product FOREIGN KEY (product_id) REFERENCES products (id),
    CONSTRAINT chk_order_items_quantity CHECK (quantity > 0),
    CONSTRAINT chk_order_items_unit_price CHECK (unit_price >= 0),
    CONSTRAINT chk_order_items_tax CHECK (tax_amount >= 0),
    CONSTRAINT chk_order_items_line_subtotal CHECK (line_subtotal >= 0),
    CONSTRAINT chk_order_items_line_total CHECK (line_total >= 0),
    CONSTRAINT chk_order_items_currency_eur CHECK (currency = 'EUR')
) ENGINE=InnoDB;
