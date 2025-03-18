# Shopstack Helm chart

Minimal chart for the four stateless Shopstack services. MySQL, Kafka and Redis
are external; set their endpoints in `values.yaml`.

```bash
helm lint deploy/helm/shopstack
helm template shopstack deploy/helm/shopstack --namespace shopstack > /tmp/rendered.yaml
helm upgrade --install shopstack deploy/helm/shopstack --namespace shopstack --wait
```

Before installing, create the three Secrets listed in `values.yaml`. The chart
does not create them and never stores credentials in values.

The UI is the public edge: its Nginx proxies `/api/` to the core service and
`/api/webhooks/stripe` plus `/payment-api/` to the payment service. The Ingress
therefore only targets the UI service. Probes use `/actuator/health` for Java
services and `/health` for the UI.

See [the runbook](../../../docs/runbook.md) for migrations and rollback.
