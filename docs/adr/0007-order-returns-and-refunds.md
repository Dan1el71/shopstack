# 0007 — Order returns with stock restoration and idempotent Stripe refunds

- Status: accepted
- Date: 2026-11-25

## Context

Paid orders had no return path. A customer could not ask for a refund, a seller
could not approve one, and there was no way to put returned units back into the
catalogue. Issuing a Stripe refund directly from the storefront would duplicate
money logic and risk charging or refunding twice on retries.

## Decision

1. `OrderReturn` belongs to one paid (`PAID`/`FULFILLED`) order and one customer.
   It contains one or more `OrderReturnItem` rows with an order-line id, product
   id, quantity and the prorated refund for that line. The refund amount is
   always computed from the persisted order lines, never from the request.
2. The lifecycle is `REQUESTED -> APPROVED -> REFUNDED`, with
   `REQUESTED -> REJECTED`. Only one non-rejected return can claim a given unit:
   creation locks the order and sums quantities already committed to
   `REQUESTED`, `APPROVED` or `REFUNDED` returns.
3. Customers create and list their own requests (`POST /api/returns`,
   `GET /api/returns/my`). A seller can list requests containing their products
   (`GET /api/returns/seller`) and decide only when every returned product belongs
   to them. Admins can list and decide any request (`GET /api/returns/admin`).
4. Approval restores stock in the same transaction, using product row locks in id
   order. `order_returns.stock_restored_at` makes restoration idempotent.
5. Approval also writes a `refund.requested` event to the transactional outbox.
   The payment service consumes it, finds the successful payment for the order,
   validates amount/currency, and calls Stripe with
   `return-refund-<returnId>` as the idempotency key. `refunds.return_id` is
   unique, so a redelivered event cannot create a second refund.
6. The payment service publishes `refund.result`. The core consumer uses its
   inbox and moves the return to `REFUNDED` only on `SUCCEEDED`. A definitive
   failure stays `APPROVED` with `refund_error` for operator reconciliation; an
   ambiguous Stripe connection error stays `PENDING` because Stripe may already
   have accepted the refund.
7. A rejection never restores stock and never calls Stripe.

## Consequences

- The customer sees the truth: approval and stock restoration happen before the
  money is refunded, and the return is not marked `REFUNDED` until Stripe
  confirms.
- The outbox makes approval and refund-request atomic; the inbox and unique
  return id make the consumer and Stripe call idempotent.
- A Stripe refund stuck in `PENDING` is retried by the payment-service
  reconciliation job with the same idempotency key and exponential backoff. After
  the configured maximum the return remains `APPROVED`, the refund records the
  error, and the result event reaches the core service. See
  [ADR 0010](0010-order-expiry-and-refund-reconciliation.md).
- Partial returns are supported line by line. Exchanges and store credit are out
  of scope.
