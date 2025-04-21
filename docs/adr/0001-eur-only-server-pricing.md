# 0001 — EUR only, with server-side order pricing

- Status: accepted
- Date: 2026-11-25

## Context

The storefront used to send display totals to the order and payment endpoints, and the
catalogue carried a currency field that was not enforced. That allowed a client to choose
an amount or a currency that did not match the catalogue.

## Decision

1. EUR is the only currency. Orders, order items, payments, Stripe charges and e-mails all
   use the `EUR` constant; there is no alternate currency path.
2. `POST /api/order` accepts only product ids and quantities. The server loads the
   authenticated user's cart, locks product rows in id order, checks stock, re-reads the
   current price and computes subtotal, tax and total with `BigDecimal` at scale 2.
3. The payment request carries the server-calculated order total. Any `amount` or `status`
   sent by the client is ignored, and the client cannot change the payment currency.
4. Stripe receives the amount in minor units (total × 100) and the stored currency. The
   webhook handler compares the intent amount and currency with the stored payment before
   it marks the payment successful.
5. The UI formats every amount through `formatCurrency` (`en-IE`, EUR, two decimals),
   including the €0.50 minimum-order message. The notification service formats amounts from
   the currency carried by the event.

## Consequences

- A malicious or stale client cannot change what is charged.
- Adding another currency later requires schema, pricing, Stripe and formatting work; it is
  deliberately not a configuration flag.
- The €0.50 minimum is a storefront guard only. The API still accepts smaller orders and
  charges the server-calculated total.
- The tax rate is a single flat rate (`shopstack.orders.tax-rate`, default `0.00`), applied
  per line. Per-country tax rules are out of scope.
