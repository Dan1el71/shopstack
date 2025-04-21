# Deployment, migrations and rollback runbook

This runbook covers the stateless Shopstack services. MySQL, Kafka and Redis are
external dependencies; the Helm chart deliberately does not install them.

## 1. Pre-deployment checklist

1. Build and publish the four images with the same immutable tag:
   `shopstack-server`, `shopstack-payment-service`,
   `shopstack-notification-service`, `shopstack-ui`.
2. Create the Kubernetes Secrets listed in `deploy/helm/shopstack/values.yaml`.
   The keys are environment variable names, never values in Git.
3. Confirm the target database, Kafka and Redis endpoints in `values.yaml`.
4. Check that the last backup of every service schema is recent and restorable.
5. Review `helm diff upgrade` (or `helm template`) before applying.
6. Verify the previous release is healthy and note its revision.

Readiness is `/actuator/health` for the Java services and `/health` for the UI.
A rollout waits for those probes before marking a pod ready.

## 2. Deploy or upgrade

```bash
helm lint deploy/helm/shopstack
helm template shopstack deploy/helm/shopstack \
  --namespace shopstack --set ingress.enabled=true > /tmp/shopstack.yaml
helm upgrade --install shopstack deploy/helm/shopstack \
  --namespace shopstack --create-namespace \
  --set global.imageTag=1.0.1 \
  --wait --timeout 10m
```

The UI service is the public edge. Its Nginx proxies:

| Public path | Backend |
|---|---|
| `/api/` | core service |
| `/api/webhooks/stripe` | payment service (signature header preserved) |
| `/payment-api/` | payment service `/api/` |
| `/swagger-ui/`, `/v3/api-docs` | core service |
| everything else | SPA files with `index.html` fallback |

The Ingress only routes the host to the UI service. If you replace the UI with a
different edge, you must reproduce this contract or add equivalent Ingress
routes before switching traffic.

## 3. Migrations

Each Java service owns its schema and runs Flyway on startup with
`spring.jpa.hibernate.ddl-auto=validate`:

- `shopstack` (core): users, catalogue, cart, orders, promotions, returns.
- `shopstack_payment_service`: payments, refunds, outbox/inbox, webhook events.
- `shopstack_notification_service`: notifications.

Rules:

1. Migrations are forward-only. Flyway Community has no `undo`.
2. Write migrations with the expand/contract pattern: add nullable columns and
   new tables first, deploy code that tolerates both shapes, and only drop or
   tighten in a later release.
3. Never edit an applied `V*` file: Flyway checksums will fail.
4. A failed migration aborts startup and leaves the pod unready. Inspect
   `flyway_schema_history`, fix forward with a new migration, and restore from
   backup only when the schema is corrupted.
5. To inspect history manually:

Run this from a host or client pod that has the MySQL client and network access
to the database (the Java images do not bundle one):

```bash
mysql -h "$DB_HOST" -u "$DB_USERNAME" -p "$DB_NAME" \
  -e "SELECT version, description, success FROM flyway_schema_history ORDER BY installed_rank"
```

Do not run a second migrator concurrently against the same schema. Flyway uses a
database lock, but a stuck lock should be investigated, not deleted blindly.

## 4. Scheduled jobs

| Job | Service | Default | Disable |
|---|---|---|---|
| Unpaid-order expiry | core | every 60 s, timeout 15 min | `ORDER_EXPIRY_ENABLED=false` |
| Refund reconciliation | payment | every 60 s, backoff 1 min..30 min, max 8 attempts | `REFUND_RECONCILE_ENABLED=false` |

Both jobs are safe on multiple replicas: each order/refund is locked and
re-checked in its own transaction. If you disable one during an incident, stale
stock or pending refunds accumulate; re-enable it before closing the incident.

Useful checks:

```sql
-- Core: stale unpaid orders
SELECT COUNT(*) FROM orders
WHERE status IN ('CREATED', 'PAYMENT_PENDING')
  AND created_at < NOW() - INTERVAL 15 MINUTE;

-- Payment: pending refunds and their next attempt
SELECT id, return_id, status, attempts, next_attempt_at, error_message
FROM refunds WHERE status = 'PENDING' ORDER BY next_attempt_at;
```

To retry an exhausted refund after fixing Stripe or the charge, set
`status='PENDING'`, `attempts=0`, `next_attempt_at=NOW()`,
`error_message=NULL`. The next run reuses the same Stripe idempotency key.

## 5. Rollback

### Application rollback

```bash
helm history shopstack -n shopstack
helm rollback shopstack <revision> -n shopstack --wait --timeout 10m
```

The previous image tag is restored, but the database is **not** rolled back.
Because migrations are forward-only, the previous release must tolerate the
current schema. If it cannot, treat this as a database incident, not a simple
`helm rollback`.

### Database restore

Only with a maintenance window and after taking a fresh backup:

1. Scale the Java deployments to zero to stop schedulers and traffic.
2. Restore the affected schema from the verified backup.
3. Run the matching release and let Flyway validate the history.
4. Scale back up and check `/actuator/health`, checkout and a test refund.

### Emergency switches

- `ORDER_EXPIRY_ENABLED=false` stops stock expiry without redeploying images.
- `REFUND_RECONCILE_ENABLED=false` stops Stripe retries.
- Scale the payment service down if Stripe is returning ambiguous errors faster
  than the backoff can absorb; pending rows remain in MySQL for later recovery.

## 6. Post-deployment verification

1. `kubectl -n shopstack rollout status deploy/<release>-shopstack-ui`.
2. Open the storefront, sign in and load the catalogue.
3. Place a low-value order with a coupon and confirm the total is discounted.
4. Confirm `payment.result` and `refund.result` consumers have no lag.
5. Check dashboards/alerts: `shopstack_orders_stale`,
   `shopstack_refunds_pending`, `shopstack_refunds_oldest_pending_seconds` and the
   outbox gauges.
6. Keep the previous Helm revision until the new one has served real traffic.
