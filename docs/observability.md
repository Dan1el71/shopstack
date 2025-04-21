# Observability

The monitoring profile (`development/docker-compose.yml`, profile `monitoring`)
starts Prometheus and Grafana. Both are pre-provisioned; no manual import is
needed.

```bash
cd development
docker compose --profile monitoring up -d prometheus grafana
# Prometheus: http://localhost:9090 (rules and firing alerts at /alerts)
# Grafana:    http://localhost:3000 (dashboard "Shopstack overview")
```

## Metrics exposure

`/actuator/health` and `/actuator/info` are public. Every other `/actuator/**`
endpoint requires a loopback or private-network socket peer; Prometheus reaches
`/actuator/prometheus` from the Compose network. `X-Forwarded-For` is not
trusted. If the service is published directly, keep the management port on a
private interface.

Custom gauges for the transactional outbox:

| Metric | Meaning |
|---|---|
| `shopstack_outbox_pending_events` | Unpublished events, including retries |
| `shopstack_outbox_ready_events` | Pending events whose retry time has arrived |
| `shopstack_outbox_oldest_pending_seconds` | Age of the oldest unpublished event |

The core and payment services each expose these gauges with their own `job`
label.

Compensation jobs add:

| Metric | Meaning |
|---|---|
| `shopstack_orders_stale` | Unpaid orders older than the expiry timeout |
| `shopstack_orders_expired_total` | Orders cancelled by the expiry sweep |
| `shopstack_orders_expiry_failed_total` | Orders the sweep could not process |
| `shopstack_refunds_pending` | Refunds waiting for a Stripe outcome |
| `shopstack_refunds_oldest_pending_seconds` | Age of the oldest pending refund |
| `shopstack_refunds_reconciliation_attempts_total{outcome}` | Retry outcomes (`succeeded`, `pending`, `failed`, `exhausted`) |

## Alert rules

`development/prometheus/alerts.yml` contains:

| Alert | Condition | Severity |
|---|---|---|
| `CheckoutServerErrorRate` | `POST /api/order` 5xx ratio > 2% for 10m | critical |
| `CheckoutLatencyHigh` | checkout p95 > 1.5s for 10m | warning |
| `PaymentServerErrorRate` | payment API 5xx ratio > 2% for 10m | critical |
| `PaymentServiceDown` | `up{job="shopstack-payment-service"} == 0` for 2m | critical |
| `KafkaConsumerLagHigh` | consumer lag > 1000 for 10m | warning |
| `OutboxBacklogGrowing` | pending events > 100 for 5m | critical |
| `OutboxDeliveryStalled` | oldest pending event > 5 minutes for 5m | critical |
| `OutboxRetryBurst` | ready events > 50 for 5m | warning |
| `OrderExpiryBacklog` | stale unpaid orders > 50 for 10m | warning |
| `OrderExpiryFailures` | expiry failures in the last 10m | warning |
| `RefundReconciliationBacklog` | pending refunds > 5 for 15m | critical |
| `RefundReconciliationStalled` | oldest pending refund > 15m | critical |
| `RefundReconciliationFailures` | failed/exhausted retries in the last 15m | warning |

Prometheus evaluates the rules without an Alertmanager, so the alerts are
visible in the UI but are not delivered anywhere. Add an `alerting` section with
a receiver before relying on paging.

## Dashboard

`development/grafana/provisioning/dashboards/shopstack-overview.json` shows:

1. HTTP request rate by service.
2. Checkout and payment p95 latency.
3. Checkout responses by status.
4. Checkout and payment 5xx ratio.
5. Outbox pending and ready backlog.
6. Oldest outbox event age and Kafka consumer lag.
7. JVM heap by service.

The load test in `perf/shopstack-load.js` and its reference numbers are described
in [performance.md](performance.md).
