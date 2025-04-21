# 0005 — Exact money, idempotent orders and stock compensation

- Status: accepted
- Date: 2026-11-25

## Context

Catalogue and cart prices were stored as `DOUBLE`. Checkout converted them to
`BigDecimal` only while building the order, so the source value already carried binary
floating point error. `POST /api/order` also created a new order and reserved stock on
every call, even when the client retried the same checkout; a failed payment left the
reserved units unavailable indefinitely.

## Decision

1. Money is exact end to end: `BigDecimal` with scale 2 in Java and `DECIMAL(19,2)` in
   MySQL. `V9__money_and_order_idempotency.sql` converts the historical `DOUBLE` columns and
   adds non-negative price checks. `V1` is left byte-for-byte unchanged so existing Flyway
   checksums remain valid.
2. `POST /api/order` requires an `Idempotency-Key` header. Orders store the key under a
   per-user unique constraint; a retry returns the original order before touching the cart,
   stock or product prices. A concurrent collision rolls back and returns `409`.
3. Checkout consumes the cart in the same transaction.
4. Stock is reserved at checkout and released when the payment fails or the order is
   cancelled (`POST /api/order/{orderId}/cancel`). `stock_restored_at` makes release
   idempotent; retrying a failed payment reserves the units again.
5. A scheduled sweep cancels `CREATED` and `PAYMENT_PENDING` orders older than the
   configured timeout and releases their stock. It is safe on every replica because each
   order is locked and re-checked in its own transaction. See
   [ADR 0010](0010-order-expiry-and-refund-reconciliation.md).

## Consequences

- A double click, a network retry or a Kafka redelivery cannot create two orders or reserve
  stock twice.
- A failed payment no longer leaks stock, and a retry can only proceed if units are still
  available.
- Cancelling a `PAYMENT_PENDING` order does not void an in-flight Stripe payment intent;
  that remains an operational/refund step.
- `V9` must run before `ddl-auto=validate` validates the new column types, which Flyway
  guarantees on application startup.
