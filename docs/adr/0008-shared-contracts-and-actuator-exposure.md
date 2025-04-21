# 0008 — Shared contracts module and non-public management endpoints

- Status: accepted
- Date: 2026-11-25

## Context

The core, payment and notification services had three copies of `BaseEntity` and
two copies of every Kafka event record. A field added to an event in one copy
could silently diverge from the consumer's copy, and the duplicated
`PaymentStatus`/`Currency`/notification enums had the same problem.

The service also exposed every Actuator endpoint anonymously, including
`/actuator/prometheus`, `/actuator/metrics` and any future endpoint added to the
exposure list.

## Decision

1. `shopstack-shared` is a small reactor module with no Spring Boot application:
   `BaseEntity`, the Kafka event records (`PaymentRequestedEvent`,
   `PaymentResultEvent`, `RefundResultEvent`, `ReturnRefundRequestedEvent`,
   `NotificationRequestedEvent`) and the shared enums (`PaymentStatus`,
   `Currency`, `ContactType`, `NotificationType`). The service modules depend on
   it and the duplicate classes were deleted.
2. Event records are contracts: fields may only be added in a
   backwards-compatible way, and a breaking change requires both producer and
   consumer to be deployed together. The JSON type mapping and trusted package
   stay `com.shopstack.kafka.events`, so Kafka configuration is unchanged.
3. `BaseEntity` carries the audit fields (`createdAt`, `updatedAt`, `createdBy`,
   `updatedBy`). Payment and notification migrations add the two nullable audit
   columns, so `ddl-auto=validate` still checks the shared mapping against every
   schema.
4. The outbox publisher stays per service: it is the only place where the event
   type → Java class mapping is service-specific. The outbox *table contract*
   (columns, claim query, retry backoff) is documented in
   [ADR 0003](0003-transactional-outbox-atomic-claim.md) and guarded by the
   duplicated publisher tests. Moving that entity into the shared module would
   make every service scan the outbox table, including notification, which does
   not own one.
5. `/actuator/health` and `/actuator/info` are public. Every other
   `/actuator/**` endpoint requires a socket peer on a loopback, link-local,
   site-local or IPv6 unique-local address. Prometheus scrapes the services from
   the Compose network; `X-Forwarded-For` is deliberately not trusted.
6. Monitoring includes real alert rules
   (`development/prometheus/alerts.yml`) and a provisioned Grafana dashboard
   (`shopstack-overview.json`). The outbox publishes pending/ready/oldest-age
   gauges so the rules do not depend on querying MySQL by hand.

## Consequences

- A single `BaseEntity` or event change is compiled once and consumed by every
  service. The reactor must build `shopstack-shared` first; the Dockerfiles
  install it before packaging a service and the CI uses `-am`.
- Service builds outside the reactor need `shopstack-shared` installed in the
  local Maven repository. `mvn -f shopstack-server/pom.xml ...` works after
  `mvn -f shopstack-shared/pom.xml install`.
- Management metrics are no longer reachable from a browser on the public
  interface. Use `docker compose exec` or the Prometheus UI instead.
- The outbox publisher remains duplicated by design, but its SQL and retry
  behaviour are specified once in ADR 0003 and covered by two tests.
