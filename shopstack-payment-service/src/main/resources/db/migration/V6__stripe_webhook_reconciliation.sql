-- Every Stripe event is recorded before it is acknowledged. Unknown payment
-- intents and amount/currency mismatches stay here with their raw payload so a
-- retry or a reconciliation job never loses the event. The primary key is the
-- Stripe event id, which also makes duplicate deliveries cheap to detect.
CREATE TABLE stripe_webhook_events (
    event_id VARCHAR(255) NOT NULL,
    event_type VARCHAR(255) NOT NULL,
    payment_intent_id VARCHAR(255) NULL,
    outcome VARCHAR(32) NOT NULL,
    payload LONGTEXT NULL,
    error_message VARCHAR(1024) NULL,
    attempts INT NOT NULL DEFAULT 1,
    received_at DATETIME(6) NOT NULL,
    processed_at DATETIME(6) NULL,
    PRIMARY KEY (event_id),
    KEY idx_stripe_webhook_outcome (outcome, received_at)
) ENGINE=InnoDB;
