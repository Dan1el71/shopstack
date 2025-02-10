-- Refund reconciliation. Ambiguous Stripe calls and Stripe `pending` refunds stay
-- PENDING and are retried with the same Stripe idempotency key. The next attempt
-- uses exponential backoff; after the configured maximum the refund is failed
-- and the result is published so the return does not stay APPROVED forever.
ALTER TABLE refunds
    ADD COLUMN attempts INT NOT NULL DEFAULT 0,
    ADD COLUMN next_attempt_at DATETIME NULL,
    ADD COLUMN last_attempt_at DATETIME NULL,
    ADD CONSTRAINT chk_refunds_attempts CHECK (attempts >= 0);

-- Rows created before this migration are due immediately.
UPDATE refunds
SET next_attempt_at = COALESCE(updated_at, created_at, NOW())
WHERE status = 'PENDING';

CREATE INDEX idx_refunds_status_next_attempt ON refunds (status, next_attempt_at);
