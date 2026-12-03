---
name: spring-cloud
description: Use when configuring Spring Cloud Gateway routes, Config Server, Eureka discovery, or client-side load balancing in CloudOps. Covers cloudOps-configs, ports 8888/8070/8071, Docker profile, and end-to-end routing verification.
---

# Spring Cloud in CloudOps

Use this skill for Gateway, Config Server, Eureka, and Spring Cloud LoadBalancer work. Read the actual `pom.xml` files first: the modules are on different Spring Boot lines.

## Version reality (verify before changing dependencies)

| Module | Spring Boot | Spring Cloud |
| --- | --- | --- |
| `configServer`, `eurekaServer` | 4.1.2 | 2025.1.4 |
| `gateway`, `projectService` | 3.3.5 | 2023.0.3 |

All modules target Java 17. Do not introduce a shared BOM or upgrade versions unless the user authorizes it. Confirm APIs against the exact version using Context7 (`use context7`) or the official docs.

## Ports and responsibilities

| Component | Port | Notes |
| --- | --- | --- |
| Config Server | 8888 | `native` profile, serves `cloudOps-configs` |
| Eureka Server | 8070 | `eurekaServer.yml` owns discovery config |
| Gateway | 8071 | Reactive Spring Cloud Gateway, no business logic |
| Project Service | 8080 | Not published to the host; reachable via Gateway |

## Config Server

- Source of truth for non-secret config is `cloudOps-configs/` (mounted at `/config-repo` in Docker).
- Services use `spring.config.import: "configserver:"` plus `spring.cloud.config.uri`, with `SPRING_CLOUD_CONFIG_URI` set in `docker-compose/default/common-config.yml`.
- In containers `localhost` is the container itself. Use service DNS (`configserver`, `eurekaserver`) for container-to-container calls.
- Config file names must match `spring.application.name`. Matching is case-insensitive on the Windows bind mount but is case-sensitive on Linux; prefer an exact lowercase name (`projectService.yml` + `projectService`).
- Never put secrets or credentials in `cloudOps-configs`.

## Eureka discovery

- Keep client settings under `eureka.client`, not `eureka.instance` (a previous bug caused fallback to `localhost:8761`).
- Service IDs register uppercase (for example `PROJECTSERVICE`); Gateway routes use `lb://PROJECTSERVICE`.
- `EUREKA_CLIENT_SERVICEURL_DEFAULTZONE` must point at `http://eurekaserver:8070/eureka/` inside Compose.
- Do not enable `spring-cloud-starter-bootstrap` together with `spring.config.import`; it double-fetches config and can override environment variables. Prefer `spring.config.import`.

## Gateway

- Routing belongs in `cloudOps-configs/gateway.yml`, not in Java.
- Current route: `Path=/projectservice/api/v1/project/**,/projectservice/api/v1/projects/**`, `StripPrefix=1`, `uri: lb://PROJECTSERVICE`.
- Keep domain rules, persistence, and authorization decisions in the owning service.
- Verify the direct service first, then the same call through the Gateway.

## Load balancing and failure scenarios

- Register two instances of a service before claiming load balancing works.
- Verify traffic is distributed and that one instance stopping does not break the route.
- Test Gateway behavior when discovery is unavailable and when the target service is down (expect a controlled error, not a hang).
- Use bounded timeouts; never retry non-idempotent writes blindly.

## Verification

```powershell
docker compose -f docker-compose/default/docker-compose.yml ps
# Eureka registry
Invoke-RestMethod http://localhost:8070/eureka/apps -Headers @{Accept="application/json"}
# Gateway to Project Service
Invoke-WebRequest http://localhost:8071/projectservice/api/v1/project/getAll
```

Report the exact commands and outputs. A gateway route is not "done" until the end-to-end call succeeds.

## Constraints

- Do not add Kafka, Keycloak, Kubernetes, or other infrastructure because it is planned.
- Do not change ports or route contracts without documenting the impact.
- Do not duplicate configuration that already lives in `cloudOps-configs`.
