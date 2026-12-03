---
name: observability
description: Use when adding health checks, Spring Boot Actuator, Micrometer metrics, Prometheus, Grafana dashboards, structured logging, or distributed tracing in CloudOps. Covers safe exposure and testable health/metrics behavior.
---

# Observability

Observability is partially present: Actuator health checks are used by Docker Compose and Eureka. Prometheus, Grafana, and tracing are planned, not implemented. Read the module `pom.xml` and current config before adding anything.

## Current state

- Actuator is present in the services.
- Docker Compose health checks call `/actuator/health` with `curl`.
- Eureka uses the Actuator health endpoint for instance status.
- No Prometheus registry, Grafana stack, or OpenTelemetry tracing is confirmed.

## Health checks

- Keep `/actuator/health` dependency-aware only where it does not make startup fragile.
- Compose and Eureka depend on health; do not remove or rename the endpoint without updating both.
- Do not expose secrets, environment values, or internal exception details through Actuator.
- Expose additional endpoints deliberately (for example `info`, `prometheus`), never `*`, in production.

## Metrics and dashboards

- Add Micrometer with the Prometheus registry before claiming Prometheus support.
- Prefer standard HTTP/JVM/datasource metrics over custom metrics.
- Dashboards must be checked into a discoverable location and referenced from docs.
- Do not hardcode Grafana credentials; use environment injection or a secret store.

## Logging and tracing

- Never log tokens, `.env` values, passwords, or full secret-bearing URLs.
- Include correlation/trace identifiers when tracing exists; do not invent a second ID scheme.
- Treat OpenTelemetry as planned infrastructure: do not add collectors or agents without authorization and a documented reason.

## Tests

- Assert `/actuator/health` returns 200 for a healthy context.
- Assert a metric is registered rather than asserting volatile runtime values.
- Keep integration tests isolated from external monitoring systems.
- Report the exact command and the observed status.

## Constraints

- Keep local resource use modest (16 GB machine): no full Prometheus/Grafana/Loki stack unless requested.
- Do not log sensitive data while debugging; use redaction.
- Document any endpoint exposure change and its security impact.
