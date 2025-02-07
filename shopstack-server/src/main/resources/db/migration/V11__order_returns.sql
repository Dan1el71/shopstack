-- Customer returns. A request covers one or more paid order lines; approval
-- restores the returned units and enqueues a Stripe refund, and the return only
-- reaches REFUNDED after the payment service confirms it.
CREATE TABLE order_returns (
    id BIGINT NOT NULL AUTO_INCREMENT,
    created_at DATETIME,
    updated_at DATETIME,
    created_by VARCHAR(255),
    updated_by VARCHAR(255),
    order_id BIGINT NOT NULL,
    user_id BIGINT NOT NULL,
    status VARCHAR(32) NOT NULL,
    reason VARCHAR(500) NOT NULL,
    refund_amount DECIMAL(19,2) NOT NULL,
    currency VARCHAR(3) NOT NULL,
    stock_restored_at DATETIME NULL,
    refunded_at DATETIME NULL,
    refund_error VARCHAR(1024) NULL,
    version BIGINT NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    KEY idx_order_returns_order (order_id),
    KEY idx_order_returns_user (user_id),
    CONSTRAINT fk_order_returns_order FOREIGN KEY (order_id) REFERENCES orders (id),
    CONSTRAINT fk_order_returns_user FOREIGN KEY (user_id) REFERENCES users (id),
    CONSTRAINT chk_order_returns_currency_eur CHECK (currency = 'EUR'),
    CONSTRAINT chk_order_returns_amount CHECK (refund_amount >= 0)
) ENGINE=InnoDB;

CREATE TABLE order_return_items (
    id BIGINT NOT NULL AUTO_INCREMENT,
    created_at DATETIME,
    updated_at DATETIME,
    created_by VARCHAR(255),
    updated_by VARCHAR(255),
    return_id BIGINT NOT NULL,
    order_item_id BIGINT NOT NULL,
    product_id BIGINT NOT NULL,
    quantity INT NOT NULL,
    refund_amount DECIMAL(19,2) NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_return_item (return_id, order_item_id),
    KEY idx_return_items_return (return_id),
    KEY idx_return_items_product (product_id),
    CONSTRAINT fk_return_items_return FOREIGN KEY (return_id) REFERENCES order_returns (id),
    CONSTRAINT fk_return_items_order_item FOREIGN KEY (order_item_id) REFERENCES order_items (id),
    CONSTRAINT chk_return_items_quantity CHECK (quantity > 0),
    CONSTRAINT chk_return_items_amount CHECK (refund_amount >= 0)
) ENGINE=InnoDB;
