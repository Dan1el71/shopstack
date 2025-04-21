# Architecture decision records

These records capture the decisions that are easy to regress: the currency and pricing
boundary, refresh-token rotation, transactional outbox delivery, Stripe webhook
idempotency and order stock compensation.

| ADR | Decision |
|---|---|
| [0001](0001-eur-only-server-pricing.md) | EUR only, with server-side order pricing |
| [0002](0002-refresh-token-rotation.md) | Hashed refresh tokens with rotation and reuse detection |
| [0003](0003-transactional-outbox-atomic-claim.md) | Transactional outbox with an atomic claim |
| [0004](0004-stripe-webhook-idempotency.md) | Verified, inbox-backed Stripe webhooks |
| [0005](0005-order-idempotency-and-stock.md) | Exact money, idempotent orders and stock compensation |
