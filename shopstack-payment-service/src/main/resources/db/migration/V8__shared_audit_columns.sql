-- BaseEntity is now the shared JPA base class and carries the same audit fields
-- as the core service. Both columns stay nullable because the payment service
-- has no authenticated auditor and writes SYSTEM through AuditorAware.
ALTER TABLE payments
    ADD COLUMN created_by VARCHAR(255) NULL,
    ADD COLUMN updated_by VARCHAR(255) NULL;

ALTER TABLE refunds
    ADD COLUMN created_by VARCHAR(255) NULL,
    ADD COLUMN updated_by VARCHAR(255) NULL;
