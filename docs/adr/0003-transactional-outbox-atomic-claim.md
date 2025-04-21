# 0003 — Transactional outbox with an atomic claim

- Status: accepted
- Date: 2026-11-25

## Context

Publishing to Kafka from the same transaction as a database write can lose an event when
the broker is unavailable, and polling without coordination lets two service instances
publish the same row.

## Decision

1. The core service and the payment service write domain events to their own
   `outbox_events` table in the same transaction as the business change.
2. `OutboxPublisher` claims a batch with one native `UPDATE`: it sets `claimed_at` and a
   random `claimed_by` owner only for rows where `published_at IS NULL`,
   `next_attempt_at <= now` and the previous claim is absent or older than 60 seconds. The
   single statement is the compare-and-set; two publishers receive disjoint rows.
3. The publisher reads the rows owned by its `claimed_by`, sends each event to Kafka and
   waits up to 10 seconds for the send result. Success marks the row published and clears
   its payload; failure records the error, increments `attempt_count`, schedules the next
   attempt and releases the claim.
4. A crashed publisher leaves a stale claim that another instance can reclaim after the
   stale-claim window.
5. Both services have an `OutboxPublisherTest` that covers successful publication, retry
   after a Kafka failure and two publishers receiving the same claim count (only the first
   publishes).

## Consequences

- An event is never lost after the database commit; delivery becomes at-least-once.
- Consumers must be idempotent. The payment service uses an inbox keyed by event id for
  Stripe deliveries; order and payment result consumers are designed around the same rule.
- The outbox table grows with unpublished retries and should be archived in a real
  deployment.
- The claim query uses MySQL syntax (`LIMIT` in `UPDATE`); the unit tests mock the
  repository and the integration suite runs the real MySQL schema.
