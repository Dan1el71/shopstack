# Shopstack

[English](README.md) · [Español](README.es.md)

An e-commerce platform built as microservices: a Spring Boot core (catalogue, users, cart, orders),
a payment service backed by Stripe, a notification service, and a React storefront. Services talk
over Kafka, persist to MySQL and cache in Redis; the development stack runs behind Nginx. Prices,
orders and payments use a single currency, the euro (EUR), and checkout totals are calculated by
the server.

## Contents

- [What it does](#what-it-does)
- [Architecture](#architecture)
- [Services](#services)
- [Currency and checkout](#currency-and-checkout)
- [Quick start](#quick-start)
- [Local development](#local-development)
- [Container images](#container-images)
- [Deployment and operations](#deployment-and-operations)
- [Testing](#testing)
- [Tech stack](#tech-stack)
- [Repository layout](#repository-layout)
- [Architecture decisions](#architecture-decisions)
- [Security notes](#security-notes)
- [Known limitations](#known-limitations)
- [License](#license)

## What it does

**Storefront**

- Catalogue with categories, photos and search.
- Cart and server-priced checkout for signed-in customers.
- Order history, order status and payment status, with EUR amounts.
- Return requests for paid orders, with seller/admin approval and Stripe refunds.
- Coupon codes validated and priced by the server, with per-order line discounts.
- Account registration, sign-in and refresh-token rotation.
- Interface translations in English (`ENG`), Romanian (`RO`) and Russian (`RU`), plus a light/dark theme.

**Sellers**

- Product management: create, edit and delete a seller's own products.
- Product photos and stock levels.
- Return requests for their own products: approve (restoring stock) or reject.

**Platform**

- Single currency EUR end to end: product display, order totals, Stripe charges and e-mails.
- Stripe payment intents with an idempotency key per attempt.
- Transactional outbox with an atomic claim, so payment and notification events survive crashes
  and concurrent publishers do not send the same event twice.
- Email notifications through SMTP (a logging seam in local development).
- Unpaid-order expiry that releases reserved stock, and automatic reconciliation of pending Stripe refunds.

## Architecture

```mermaid
flowchart LR
    UI["React storefront (Vite)"] --> Nginx["Nginx"]
    Nginx --> Server["shopstack-server :8081"]
    Nginx --> Payment["payment-service :8082"]
    Nginx --> Notify["notification-service :8083"]
    Server --> MySQL[("MySQL")]
    Payment --> MySQL
    Notify --> MySQL
    Server --> Redis[("Redis")]
    Server --> Kafka[("Kafka")]
    Payment --> Kafka
    Kafka --> Notify
    Payment --> Stripe["Stripe API"]
    Notify --> SMTP["SMTP"]
```

The production UI image is a complete edge: its Nginx serves the SPA and routes `/api/` to the
core service, the Stripe webhook and `/payment-api/` to the payment service. Compose keeps a
separate edge Nginx for development, but the UI image no longer needs one. The core service handles authentication with signed JWTs and
rotating refresh tokens. Checkout is server-side: the browser sends only product ids and quantities,
and the core service reloads the cart, locks the products, recalculates every amount in euro and
persists the order. Payment and notification work is asynchronous, with Kafka carrying domain events
and MySQL holding an outbox so a crash cannot lose a payment event.

## Services

| Service | Port | Responsibility |
|---|---|---|
| `shopstack-server` | 8081 | Users, authentication, products, categories, cart, orders |
| `shopstack-payment-service` | 8082 | Stripe payment intents, payment state, idempotency |
| `shopstack-notification-service` | 8083 | Email notifications from order and payment events |
| `shopstack-ui` | 8080 (nginx) | React storefront with Vite |

Infrastructure: MySQL 8, Kafka (KRaft), Redis 7 and Nginx, all defined in
`development/docker-compose.yml`.

## Currency and checkout

- **One currency.** EUR is the only currency accepted, stored, charged and formatted. There is no
  alternate currency path in the code or configuration.
- **Exact money.** Catalogue and cart prices are `BigDecimal` in Java and `DECIMAL(19,2)` in MySQL
  (`V9__money_and_order_idempotency.sql` converts the historical `DOUBLE` columns), so no binary
  floating point error ever reaches a charge.
- **Server-side pricing.** `POST /api/order` accepts an optional list of product ids and quantities.
  Amounts, status and currency in the request are ignored. The server loads the authenticated user's
  cart, locks product rows in id order, re-reads the current prices, checks stock and computes
  subtotal, tax and total with `BigDecimal`.
- **Idempotent orders.** `POST /api/order` requires an `Idempotency-Key`. A retry with the same key
  returns the original order without reserving stock again; the key is unique per user. The
  cart is consumed when the order is created.
- **Stock compensation.** A failed payment releases the order's stock reservation
  (`stock_restored_at`), a payment retry reserves it again, and `POST /api/order/{id}/cancel`
  cancels an unpaid order and releases its units. Both operations are idempotent.
- **Returns and refunds.** A customer can request a full or partial return for a `PAID` or
  `FULFILLED` order (`POST /api/returns`). The server locks the order, rejects quantities above the
  purchased amount and computes the refund from the order-line snapshot. Approval restores stock
  and writes a `refund.requested` event to the outbox; the payment service validates the original
  successful payment and calls Stripe with one idempotency key per return. The return only reaches
  `REFUNDED` after the `refund.result` event confirms `SUCCEEDED`. Sellers may decide requests whose
  products all belong to them; admins may decide any request. See
  [ADR 0007](docs/adr/0007-order-returns-and-refunds.md).
- **Promotions and coupons.** `POST /api/order` accepts an optional `promotionCode`. The server
  validates the code against the persisted cart, the validity window and the total/per-user
  redemption limits, locks the promotion row and computes the discount itself. The discount is
  snapshotted on the order and allocated across the lines, so returns refund what was actually paid.
  `POST /api/promotions/quote` is only a cart preview; admins manage codes under
  `/api/admin/promotions`. See [ADR 0009](docs/adr/0009-promotions-and-coupons.md).
- **Abandoned checkouts.** A scheduled sweep cancels `CREATED`/`PAYMENT_PENDING` orders older than
  `ORDER_EXPIRY_TIMEOUT` (15 minutes by default), releases stock and records a metric. The job is
  safe on every replica because each order is locked and re-checked. A late successful charge for an
  expired order follows the operator-refund path.
- **Refund reconciliation.** A payment-service job retries `PENDING` refunds with the stable
  `return-refund-<returnId>` Stripe idempotency key, exponential backoff and a terminal failure after
  `REFUND_RECONCILE_MAX_ATTEMPTS` (8 by default). See
  [ADR 0010](docs/adr/0010-order-expiry-and-refund-reconciliation.md).
- **Server-side payment.** `POST /api/payment/{orderId}` records a payment for the order total and
  publishes a `payment.requested` event; the Stripe charge uses that server amount, never the amount
  sent by the browser. Stripe webhooks are also checked against the stored amount and currency.
- **Pending is not success.** The HTTP 200 from `POST /api/payment/{orderId}` only means the request
  was accepted. The storefront shows a pending state and polls `GET /api/order/{id}` until the order
  and payment are `PAID`/`SUCCEEDED` (success) or `PAYMENT_FAILED`/`FAILED`/`CANCELLED` (failure).
  It never clears the form or shows "order placed" before that confirmation.
- **Formatting.** The storefront formats every amount with `formatCurrency` (`en-IE` locale, EUR,
  two decimals), including the €0.50 minimum-order message. The notification service formats e-mail
  amounts from the currency carried by the event.
- **Tax.** `shopstack.orders.tax-rate` is a single flat rate and defaults to `0.00`; it is applied per
  line when an order is created.

## Quick start

```bash
cd development
cp .env.example .env            # fill in the required values
docker compose up --build
```

The storefront is served at `http://localhost`. Compose publishes MySQL and Kafka for local
debugging; Redis is bound to `127.0.0.1` and requires a password. Nginx applies a strict limit to
`/api/auth/` and a generic per-IP budget to every other API route.

The stack refuses to start until these secrets are set (see `development/.env.example`):

| Variable | Used by |
|---|---|
| `MYSQL_ROOT_PASSWORD` | MySQL and every service that connects to it |
| `JWT_SECRET` | core service (token signing) |
| `REDIS_PASSWORD` | Redis and the core service's cache |
| `STRIPE_API_KEY` | payment service |
| `MAIL_USERNAME`, `MAIL_PASSWORD` | notification service |

`STRIPE_WEBHOOK_SECRET` and `AUTH_COOKIE_SECURE` are optional locally; set the first to
receive Stripe callbacks and the second to `true` when the stack is served over HTTPS.

When a service is started directly with Maven (outside Compose), export `DB_USERNAME` and
`DB_PASSWORD` as well; Compose overrides `SPRING_DATASOURCE_*` with `MYSQL_ROOT_PASSWORD`.

## Local development

```bash
# infrastructure only
cd development && docker compose up mysql kafka redis

# Database credentials for direct runs (Compose sets SPRING_DATASOURCE_* itself)
export DB_USERNAME=root
export DB_PASSWORD='your-mysql-root-password'
export REDIS_PASSWORD='your-redis-password'

# shared contracts must be in the local Maven repository for module builds
mvn -f shopstack-shared/pom.xml install -DskipTests

# core service and friends
cd shopstack-server && mvn spring-boot:run
cd shopstack-payment-service && mvn spring-boot:run
cd shopstack-notification-service && mvn spring-boot:run

# storefront
cd shopstack-ui && npm ci && npm run dev
```

Java 21+ and Node 20.19+ (or 22.12+) are required. Each service owns its schema
(`shopstack`, `shopstack_payment_service`, `shopstack_notification_service`) and applies Flyway
migrations on start.

## Container images

Each module has a production Dockerfile. The Java images run as the unprivileged `shopstack` user
(UID 1001), read `JAVA_OPTS` (G1, 75% of the container memory and exit on OOM by default) and
healthcheck `/actuator/health`. The UI image builds the Vite bundle and is a self-contained Nginx
edge on port 8080: it serves the SPA with `/health` and SPA fallback, routes `/api/` to the core,
and routes `/api/webhooks/stripe` plus `/payment-api/` to the payment service. The upstreams come
from `CORE_UPSTREAM` and `PAYMENT_UPSTREAM` (rendered with `envsubst`), and the bundle defaults to a
same-origin API instead of `localhost`. Set `VITE_API_BASE_URL` only when the API lives on another
origin.

```bash
docker build -t shopstack/shopstack-server shopstack-server
docker build -t shopstack/shopstack-payment-service shopstack-payment-service
docker build -t shopstack/shopstack-notification-service shopstack-notification-service
docker build -t shopstack/shopstack-ui shopstack-ui
```

GitHub Actions builds all four images in the `images` matrix job.

## Deployment and operations

The production path is Kubernetes: a minimal Helm chart lives in
[`deploy/helm/shopstack`](deploy/helm/shopstack). It deploys the four services behind the UI Nginx,
with probes, resource requests/limits and references to existing Secrets; MySQL, Kafka and Redis are
external dependencies. CI runs `helm lint` and `helm template` and validates the production Nginx
config with `nginx -t`.

```bash
helm lint deploy/helm/shopstack
helm template shopstack deploy/helm/shopstack --namespace shopstack > /tmp/shopstack.yaml
helm upgrade --install shopstack deploy/helm/shopstack --namespace shopstack --wait
```

Flyway runs on service startup and is forward-only. The
[deployment, migration and rollback runbook](docs/runbook.md) covers the secret contract, expand and
contract rules, emergency switches for both schedulers, and database restore.

## Testing

```bash
# backend: 372 unit test methods across the three services, with JaCoCo gates
mvn -B verify -Pcoverage -Dit.skip=true

# storefront: 69 Jest tests, coverage gates and a production build
cd shopstack-ui && npm ci && npm run test:coverage -- --watchAll=false && npm run build
```

The backend `coverage` profile enforces line and branch thresholds per service (server 80%/60%,
payment 65%/50%, notification 70%/40%). The UI Jest configuration enforces 65% statements/lines,
50% functions and 40% branches. Reports are written under each `target/site/jacoco/` and
`shopstack-ui/coverage/`. The local verification run recorded server 86.49%/65.73%, payment
82.38%/64.88%, notification 73.33%/60.00% and UI 74.39% statements / 73.78% lines / 50.88%
branches / 58.52% functions, all above their gates.

The `shopstack-it` module holds 60 black-box integration test methods built with Testcontainers
(MySQL, Kafka and Redis) and RestAssured. They boot the real service, so they need Docker but no
external stack:

```bash
mvn -B -pl shopstack-it -am test -Dit.skip=false
```

GitHub Actions runs the same integration command in its `integration` job; Testcontainers talks to
the Docker daemon provided by the `ubuntu-latest` runner.

`PaymentFlowIntegrationTest` in `shopstack-payment-service` boots that service with H2 and a mocked
Stripe client, then drives the real inbox, outbox and webhook code. It covers the ambiguous
timeout → `payment_intent.succeeded` repair path without network or Docker. The black-box
`shopstack-it` suite does not boot the payment process itself: it consumes the real
`payment.requested` event and publishes `payment.result` events, so the core-side state machine,
stock compensation and Kafka path run against MySQL and Kafka for real.

The Flyway smoke test compares the applied history with the migrations on the classpath instead of
hard-coding a migration count, so adding a new `V*` file does not break the suite.

## Interface

| Storefront | Cart and checkout |
|---|---|
| ![Storefront](docs/screenshots/02-storefront.png) | ![Cart](docs/screenshots/03-cart.png) |

| Seller products | Add product |
|---|---|
| ![Seller products](docs/screenshots/05-seller-products.png) | ![Add product](docs/screenshots/06-add-product.png) |

| Sign in | Search |
|---|---|
| ![Sign in](docs/screenshots/01-login.png) | ![Search](docs/screenshots/07-search.png) |

![Walkthrough](docs/screenshots/shopstack-flow.gif)

Screenshots taken from the Compose stack with the demo catalogue.

## Demo data

```bash
cd development
docker compose up -d mysql redis kafka shopstack-server shopstack-ui nginx
./seed/seed-demo.sh
```

The script loads six products and two accounts (`seller` and `user`, both with
`DemoPassw0rd!`). See [development/seed](development/seed/README.md).

## Observability and load

Every service exposes Micrometer metrics at `/actuator/prometheus`. The endpoint is
public only for `health` and `info`; the rest requires a private-network peer, which
is how Prometheus reaches it. The monitoring profile adds Prometheus with checkout,
payment, Kafka-lag and outbox alert rules plus a provisioned Grafana dashboard:

```bash
docker compose --profile monitoring up -d prometheus grafana
# Prometheus: http://localhost:9090 (alerts at /alerts)
# Grafana:    http://localhost:3000 (Shopstack overview dashboard)
```

The outbox publishes `shopstack_outbox_pending_events`,
`shopstack_outbox_ready_events` and `shopstack_outbox_oldest_pending_seconds`, so a
stalled publisher is visible before notifications or payment results stop arriving.
The compensation jobs publish `shopstack_orders_stale`,
`shopstack_orders_expired_total`, `shopstack_refunds_pending`,
`shopstack_refunds_oldest_pending_seconds` and
`shopstack_refunds_reconciliation_attempts_total`, with alert rules for backlogs and exhausted
retries.
The alert conditions and dashboard panels are documented in
[observability.md](docs/observability.md).

```bash
k6 run perf/shopstack-load.js
```

The script keeps 10 virtual users browsing the catalogue for 30 seconds and fails
if p95 exceeds 500 ms or the error rate exceeds 1%. Results from the reference run
are in [docs/performance.md](docs/performance.md).

## Stripe webhooks

`payment-service` exposes `POST /api/webhooks/stripe`. The endpoint verifies the
`Stripe-Signature` header against `STRIPE_WEBHOOK_SECRET`, applies
`payment_intent.succeeded` and `payment_intent.payment_failed` to the local payment
and publishes the result once. A duplicate delivery is ignored by the inbox. A
`succeeded` event can repair a payment that the synchronous call marked `FAILED`
(for example after an earlier timeout), while a late `payment_failed` event never
downgrades a payment that already succeeded. A network timeout from Stripe leaves
the payment `PENDING`, not `FAILED`, so the webhook remains authoritative.

Every delivery is recorded in `stripe_webhook_events` with its raw payload and attempt
count. An unknown payment intent (typically a webhook that arrived before the payment
transaction committed) returns `503` with `Retry-After`, so Stripe retries instead of
losing the event. An amount/currency mismatch returns `409` and stays in the table for
reconciliation. Only processed, duplicate and explicitly ignored events return `200`.

## Tech stack

| Area | Technologies |
|---|---|
| Backend | Java 21, Spring Boot 3.5, Spring Security, Spring Data JPA, Flyway, Kafka, Redis, MySQL 8 |
| Payments | Stripe Java SDK, idempotency keys, transactional outbox |
| Frontend | React 18, TypeScript, Vite, MUI, Redux Toolkit, i18next-style dictionaries |
| Delivery | Docker Compose, Nginx, Helm, GitHub Actions |

## Repository layout

```
shopstack-shared/              shared JPA base entity and Kafka event contracts
shopstack-server/              core API: users, products, cart, orders
shopstack-payment-service/     Stripe payments and outbox
shopstack-notification-service/ email notifications
shopstack-ui/                  React storefront
shopstack-it/                  Testcontainers integration tests
development/                   Docker Compose, Nginx and MySQL bootstrap
deploy/helm/shopstack/         Minimal production Helm chart
docs/adr/                      Architecture decision records
```

## Architecture decisions

The decisions that shape pricing, authentication, delivery guarantees and webhooks are recorded in
[`docs/adr/`](docs/adr/README.md).

## Security notes

- Passwords are hashed with BCrypt and must have 12–255 characters with an uppercase letter, a
  lowercase letter, a digit and a symbol (`PasswordPolicy`). The same rule applies to registration
  and password changes; the storefront only mirrors the hint.
- Access tokens are short-lived JWTs with `iss`, `aud`, `jti` and a `tv` (token version) claim.
  Signature, issuer and audience are all verified before a request is authenticated, so a token
  minted for another service cannot be replayed. Logout, password change and admin role/status
  changes increment the user's `token_version` and revoke refresh tokens, so every access token
  issued before the change is rejected by `JwtAuthFilter` immediately. Disabled accounts are
  rejected by both login and the filter. See
  [ADR 0006](docs/adr/0006-password-policy-and-token-revocation.md).
- Refresh tokens rotate, are stored as SHA-256 hashes and are grouped in families for reuse
  detection.
- Every payment attempt carries an idempotency key, so retries cannot charge twice. Reusing a
  completed or pending key is a no-op; reusing the key of a `FAILED` attempt returns `409` with
  `payment_retry_requires_new_idempotency_key`, and the storefront drops the key so the next click
  creates a fresh attempt. Order creation also requires an `Idempotency-Key` with a unique
  constraint. Stripe webhook events are stored in an inbox and compared with the order amount and
  currency before they are applied; unknown or mismatched events are persisted for reconciliation
  and never acknowledged with `200`.
- The API is only exposed through Nginx, which also sends `Content-Security-Policy`, HSTS,
  `X-Content-Type-Options`, `X-Frame-Options`, `Referrer-Policy` and `Permissions-Policy` headers.
  Nginx does not inherit `add_header` into a location that declares its own, so `/api/auth/` and the
  storefront asset location repeat the full set; `NginxSecurityHeadersTest` parses both configs and
  fails if the set is dropped. The production Dockerfiles for the storefront use the same headers.
- Redis is password-protected and published only on loopback. The application does not cache `User`
  entities: the entity contains the BCrypt hash, roles and token version, so only non-sensitive
  read models such as the category list are cached.
- `/actuator/health` and `/actuator/info` are public; metrics and Prometheus require a
  loopback/private-network peer, so a future actuator endpoint cannot become public by accident.
- Secrets come from environment variables; the sample values in the Compose file are placeholders.
- The production Dockerfiles run the Java services as an unprivileged user and include healthchecks.
- Shared event and entity contracts live in `shopstack-shared`; see
  [ADR 0008](docs/adr/0008-shared-contracts-and-actuator-exposure.md).

## Known limitations

- `npm audit` reports two moderate advisories in `react-router` 6.x. The fix requires React Router 7,
  a breaking major upgrade, so it was not forced. `vite` was upgraded to 7.3.8 and no high or
  production-runtime advisory remains: `npm audit --omit=dev --audit-level=high` exits 0.
- The €0.50 minimum order amount is a storefront guard. The API does not reject smaller orders;
  the amount actually charged is still the server-calculated order total.
- The access token lives only in memory (the `jwt` slice is blacklisted from Redux Persist); a page
  reload needs a refresh-token round trip. Refresh tokens are HttpOnly cookies.
- Sellers manage their own products, but there is no seller-wide order view: `/api/order/my-orders`
  returns only the authenticated buyer's orders.
- Refunds use Stripe's server-side refund API with a stable idempotency key and an outbox/inbox.
  Pending refunds are retried automatically with backoff; after the configured maximum the return
  stays `APPROVED` with the error recorded for an operator. Exchanges and store credit are not
  implemented.
- Promotions are one per order. Stacking, product-scoped coupons and automatic campaigns are not
  implemented, and there is no admin promotion screen in the storefront (the admin API and Swagger
  cover it).
- Email uses SMTP credentials in plain environment variables.
- There is no product search index; search runs against MySQL.
- There is no browser end-to-end suite; UI coverage comes from Jest and Testing Library, and the
  backend integration suite is black-box over HTTP/Kafka.

## License

MIT. See [LICENSE.md](LICENSE.md).
