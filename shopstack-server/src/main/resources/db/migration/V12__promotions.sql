-- Promotions are server-priced coupons. The order snapshots the code and the
-- total discount; each line stores its share so returns refund the amount the
-- buyer actually paid. Redemptions are unique per order, which makes usage-limit
-- enforcement safe together with the pessimistic lock on the promotion row.
ALTER TABLE orders
    ADD COLUMN promotion_code VARCHAR(64) NULL,
    ADD COLUMN discount_amount DECIMAL(19,2) NOT NULL DEFAULT 0.00,
    ADD CONSTRAINT chk_orders_discount CHECK (discount_amount >= 0);

ALTER TABLE order_items
    ADD COLUMN discount_amount DECIMAL(19,2) NOT NULL DEFAULT 0.00,
    ADD CONSTRAINT chk_order_items_discount CHECK (discount_amount >= 0);

CREATE TABLE promotions (
    id BIGINT NOT NULL AUTO_INCREMENT,
    created_at DATETIME,
    updated_at DATETIME,
    created_by VARCHAR(255),
    updated_by VARCHAR(255),
    code VARCHAR(64) NOT NULL,
    type VARCHAR(16) NOT NULL,
    value DECIMAL(19,2) NOT NULL,
    minimum_order_amount DECIMAL(19,2) NOT NULL DEFAULT 0.00,
    valid_from DATETIME NULL,
    valid_until DATETIME NULL,
    max_redemptions INT NULL,
    max_redemptions_per_user INT NULL,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    version BIGINT NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    UNIQUE KEY uk_promotions_code (code),
    KEY idx_promotions_active_window (active, valid_from, valid_until),
    CONSTRAINT chk_promotions_type CHECK (type IN ('PERCENTAGE', 'FIXED')),
    CONSTRAINT chk_promotions_value CHECK (value > 0),
    CONSTRAINT chk_promotions_minimum CHECK (minimum_order_amount >= 0),
    CONSTRAINT chk_promotions_max_redemptions CHECK (max_redemptions IS NULL OR max_redemptions > 0),
    CONSTRAINT chk_promotions_max_per_user CHECK (max_redemptions_per_user IS NULL OR max_redemptions_per_user > 0),
    CONSTRAINT chk_promotions_window CHECK (valid_from IS NULL OR valid_until IS NULL OR valid_from < valid_until)
) ENGINE=InnoDB;

CREATE TABLE promotion_redemptions (
    id BIGINT NOT NULL AUTO_INCREMENT,
    created_at DATETIME,
    updated_at DATETIME,
    created_by VARCHAR(255),
    updated_by VARCHAR(255),
    promotion_id BIGINT NOT NULL,
    order_id BIGINT NOT NULL,
    user_id BIGINT NOT NULL,
    code VARCHAR(64) NOT NULL,
    discount_amount DECIMAL(19,2) NOT NULL,
    redeemed_at DATETIME NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_promotion_redemptions_order (order_id),
    KEY idx_promotion_redemptions_promotion (promotion_id),
    KEY idx_promotion_redemptions_user (user_id),
    CONSTRAINT fk_promotion_redemptions_promotion FOREIGN KEY (promotion_id) REFERENCES promotions (id),
    CONSTRAINT fk_promotion_redemptions_order FOREIGN KEY (order_id) REFERENCES orders (id),
    CONSTRAINT fk_promotion_redemptions_user FOREIGN KEY (user_id) REFERENCES users (id),
    CONSTRAINT chk_promotion_redemptions_discount CHECK (discount_amount > 0)
) ENGINE=InnoDB;
