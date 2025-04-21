# 0004 — Verified, inbox-backed Stripe webhooks

- Status: accepted
- Date: 2026-11-25

## Context

Stripe retries webhooks and may deliver events out of order. A webhook that is trusted
without verification, or applied twice, can mark the wrong payment as successful.

## Decision

1. `POST /api/webhooks/stripe` reads the raw request body and verifies the
   `Stripe-Signature` header with `STRIPE_WEBHOOK_SECRET` before parsing it. If the secret
   is missing the endpoint returns 503; a missing or invalid signature returns 400.
2. Only `payment_intent.*` events with a `PaymentIntent` payload are considered. Other
   events are acknowledged and ignored.
3. The event id is stored in `inbox_events` as `stripe:<eventId>`; an existing id means the
   event is a duplicate and is acknowledged without a second side effect.
4. The intent amount (minor units) and currency must match the stored payment. The amount
   is converted to major units with `movePointLeft(2)` and compared with `BigDecimal`; a
   mismatch returns `MISMATCH`, does not change the payment and is stored for reconciliation.
5. Every delivery is recorded in `stripe_webhook_events` with the raw payload and attempt
   count. An unknown payment intent returns `503` with `Retry-After` (Stripe retries);
   a mismatch returns `409`. Neither is acknowledged with `200`.
6. A payment already in `SUCCEEDED` or `FAILED` is treated as a duplicate. Otherwise
   `payment_intent.succeeded` or `payment_intent.payment_failed` updates the payment and
   publishes the result through the payment service outbox.

## Consequences

- Replays and Stripe retries are safe, including after a payment reached a final state.
- The webhook secret must be configured in every environment that receives real Stripe
  traffic; without it the endpoint is intentionally unavailable.
- The endpoint trusts the Stripe event id as the idempotency key, not the payment intent
  id, so two different event ids for the same intent are still processed in event order.
- The inbox and `stripe_webhook_events` tables grow with delivered events and should be
  archived in a real deployment.
- Unknown or mismatched events remain queryable for an operator or a replay job; the raw
  payload is retained so the event can be re-driven after the payment row is repaired.
