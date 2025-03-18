-- EUR is the only currency accepted by Shopstack. Payments keep the currency
-- received from the order event so the Stripe charge and webhook checks agree.
ALTER TABLE payments
    ADD COLUMN currency VARCHAR(3) NOT NULL DEFAULT 'EUR',
    ADD CONSTRAINT chk_payments_currency_eur CHECK (currency = 'EUR');
