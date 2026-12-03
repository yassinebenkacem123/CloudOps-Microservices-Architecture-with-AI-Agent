---
name: resilience
description: Use when adding or testing Resilience4j circuit breakers, retries, timeouts, bulkheads, rate limiting, or inter-service failure handling in CloudOps. Covers CLOSED/OPEN/HALF_OPEN states, HTTP 429, fallbacks, and deterministic tests.
---

# Resilience and failure handling

Resilience4j is planned but not yet a dependency in the current modules. Confirm the actual `pom.xml` before writing imports. Do not add Resilience4j unless the feature genuinely needs fault isolation and the user authorizes the dependency.

## When to use which pattern

| Pattern | Use for | Avoid |
| --- | --- | --- |
| Timeout | Every remote call | Unbounded waits |
| Retry | Idempotent reads / safe operations | Non-idempotent writes |
| Circuit breaker | Repeated failing dependency | Hiding real errors permanently |
| Bulkhead | Isolating slow dependencies | Global thread-pool starvation |
| Rate limiter | Protecting an API / tenant | Turning 429 into silent data loss |
| Fallback | Degraded, documented response | Returning stale data as authoritative |

## Rules

- Use bounded timeouts on all HTTP clients (Feign, RestClient, WebClient, Gateway).
- Retry only idempotent operations, with exponential backoff and a cap.
- A circuit breaker must have a defined fallback or a deliberate, documented failure.
- Rate limits must be per-identity or per-tenant when authentication exists; return HTTP 429 with a clear error body.
- Do not retry inside both Gateway and the target service without a reason.
- Prefer configuration in the service's config file over hardcoded thresholds.

## Required tests (failure scenarios)

- Circuit breaker: assert CLOSED under success, OPEN after threshold, and HALF_OPEN recovery.
- Retry: assert the expected number of attempts and that non-idempotent calls are not retried.
- Timeout: a slow stub must fail fast and map to the documented status.
- Rate limiting: assert HTTP 429 after the limit and success below it.
- Bulkhead: one saturated dependency must not exhaust unrelated calls.
- Gateway: a downstream service being down must return a controlled error, not hang.

Keep tests deterministic: use a controllable stub server (`MockWebServer` or WireMock) and Awaitility or virtual time instead of fixed sleeps.

## Verification

- Run the module's unit and integration tests.
- If the behavior is only configuration, state exactly which properties and defaults apply.
- Report any dependency added, its version, and why it is compatible with the module's Spring Boot line.

## Constraints

- Do not introduce distributed infrastructure prematurely.
- Do not weaken existing tests to make a resilience test pass.
- Document any change to default thresholds or error contracts.
