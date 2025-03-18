-- Atomic outbox claim. Publishers claim a batch with a single UPDATE, so two
-- instances never publish the same row. A stale claim can be reclaimed after a crash.
ALTER TABLE outbox_events
    ADD COLUMN claimed_at DATETIME(6) NULL,
    ADD COLUMN claimed_by VARCHAR(64) NULL;

CREATE INDEX idx_outbox_claimed ON outbox_events(claimed_at, claimed_by);
