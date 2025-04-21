# 0010 — Unpaid-order expiry and refund reconciliation

## Context

Two asynchronous paths could otherwise hold state forever:

1. An order that reaches `PAYMENT_PENDING` (or stays `CREATED`) while the buyer
   abandons checkout keeps its stock reserved. Manual cancellation is not an
   operations strategy.
2. An ambiguous Stripe connection failure, or a Stripe refund that remains
   `pending`, leaves a `PENDING` refund and an `APPROVED` return with no further
   action.

Both need a scheduled, retry-safe compensation path with visible metrics.

## Decision

### Order expiry

- A scheduler in the core service sweeps `CREATED` and `PAYMENT_PENDING` orders
  older than `app.orders.expiry.timeout` (default `PT15M`).
- Each order is processed in its own transaction: lock the order, re-check its
  status and creation time, transition to `CANCELLED`, release stock through the
  idempotent `OrderStockService`, save.
- The sweep runs on every replica. The row lock plus the re-check makes the
  shared database the arbiter, so a payment result and the sweep cannot both win.
- A late `SUCCEEDED` payment for an expired order follows the existing
  operator-refund path and is logged as an error.

### Refund reconciliation

- A scheduler in the payment service selects `PENDING` refunds whose
  `next_attempt_at` is due.
- Each refund is locked and retried with the stable Stripe idempotency key
  `return-refund-<returnId>`, so a retry returns the original refund instead of
  creating a second one.
- Delays start at `app.refunds.reconcile.initial-delay` (default 1 minute) and
  double up to `max-delay` (default 30 minutes).
- After `max-attempts` (default 8) the refund becomes `FAILED` with
  `refund_reconciliation_exhausted` or `refund_still_pending_at_stripe`, and the
  result is published so the core return records the error. An operator can
  reset `attempts` and `next_attempt_at` after fixing the cause.
- Ambiguous failures stay `PENDING` until they succeed or exhaust their retries.

## Consequences

- Stock does not stay reserved by abandoned checkouts.
- Refunds converge without manual polling, and every retry is idempotent.
- Both jobs are safe to run on multiple replicas but should not be disabled
  silently: metrics and alert rules cover stale orders and pending refunds.
- The expiry timeout must be longer than a normal Stripe confirmation. If the
  business wants longer payment windows, raise `ORDER_EXPIRY_TIMEOUT` rather than
  disabling the sweep.
