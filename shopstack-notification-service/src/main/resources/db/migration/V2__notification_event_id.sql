-- Kafka delivers at least once, so the same notification.requested event can be
-- consumed more than once. The domain event id makes the row idempotent and lets
-- a retry after a failed delivery reuse it instead of creating a duplicate.
ALTER TABLE notifications
    ADD COLUMN event_id VARCHAR(255) NULL,
    ADD CONSTRAINT uk_notifications_event_id UNIQUE (event_id);
