-- Refunds issued for approved returns. return_id is the idempotency anchor:
-- one return can produce at most one Stripe refund row.
CREATE TABLE refunds (
    id BIGINT NOT NULL AUTO_INCREMENT,
    created_at DATETIME,
    updated_at DATETIME,
    return_id BIGINT NOT NULL,
    order_id BIGINT NOT NULL,
    payment_id BIGINT NULL,
    stripe_refund_id VARCHAR(255) NULL,
    amount DECIMAL(19,2) NOT NULL,
    currency VARCHAR(3) NOT NULL,
    status VARCHAR(50) NOT NULL,
    error_message VARCHAR(1024) NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_refunds_return (return_id),
    KEY idx_refunds_order (order_id),
    CONSTRAINT chk_refunds_currency_eur CHECK (currency = 'EUR'),
    CONSTRAINT chk_refunds_amount CHECK (amount > 0)
) ENGINE=InnoDB;
