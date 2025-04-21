# 0009 — Server-priced promotions and coupons

## Context

Coupons are user-controlled input. Trusting a client-calculated discount or a
client-supplied total would let a buyer choose the price. A promotion also has
limits (validity window, minimum basket, total and per-user redemptions) that
must hold under concurrent checkouts.

## Decision

- `Promotion` stores the normalized code, `PERCENTAGE` or `FIXED` type, value,
  minimum order amount, optional validity window, optional total/per-user
  redemption limits and an active flag.
- `PromotionRedemption` records one use per order. `order_id` is unique, which is
  the idempotency anchor for a redemption.
- Checkout sends only a code. The server reloads the cart, re-prices products,
  then validates the promotion against the gross amount (goods plus tax).
  - `PERCENTAGE`: `amount × value / 100`, rounded half-up to cents.
  - `FIXED`: the configured amount, capped at the order amount.
- Checkout loads the promotion with `SELECT ... FOR UPDATE`. The lock serializes
  redemptions for that code, so two concurrent orders cannot both pass the last
  remaining slot. The unique order id protects retries.
- The discount is recorded on the order and allocated proportionally across the
  order lines. `order_items.line_total` becomes the amount actually paid for
  those units, so returns refund the discounted amount instead of the list
  price. The line allocation uses the last line for the rounding remainder.
- Checkout recalculates everything after a quote. `POST /api/promotions/quote`
  exists for the cart UI and is never authoritative.
- Admin endpoints live under `/api/admin/promotions`; the buyer quote endpoint is
  `/api/promotions/quote`.

## Consequences

- A coupon can be used once per order and the limits are database-enforced.
- Historical orders and redemptions keep the code and amount snapshots.
- The current model supports one promotion per order. Stacking promotions,
  product-scoped coupons and automatic campaigns are out of scope.
- Discount allocation changes return amounts; the return tests and line
  snapshots must keep using `line_total`, not the pre-discount subtotal.
