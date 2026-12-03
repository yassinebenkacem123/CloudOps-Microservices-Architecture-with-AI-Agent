---
name: event-driven
description: Use when designing or reviewing CloudOps asynchronous workflows, domain events, transactional outbox, idempotent consumers, Kafka, retries, and dead-letter handling. Kafka is planned, not implemented - confirm before adding it.
---

# Event-driven architecture

Kafka and asynchronous workflows are planned but not implemented. Per `AGENTS.md`, do not add Kafka or related infrastructure merely because it is on the roadmap. This skill governs design and, once authorized, implementation.

## Current state

- Communication is synchronous REST through the Gateway.
- No Kafka dependency or event publisher/consumer exists in the modules.
- Deployment lifecycle, notifications, and AI agent workflows are future scope.

## Design rules (when authorized)

- Each service owns its data and publishes facts about its own aggregate; no shared business tables.
- Use events for state changes that other services need, and REST when the caller needs an immediate answer.
- Use the transactional outbox pattern so the database change and the event are committed together.
- Consumers must be idempotent: deduplicate by event ID or a natural business key.
- Assume at-least-once delivery; design for duplicates and out-of-order arrival.
- Define retry/backoff and a dead-letter path; alert on DLQ growth.
- Version event schemas and keep payloads backward compatible.
- Keep event contracts explicit and documented; do not leak persistence entities into events.

## Testing expectations

- Duplicate delivery must not double-apply a state change.
- Consumer restart must resume safely.
- Poison messages must reach the DLQ without blocking the partition.
- Use Testcontainers Kafka for real broker behavior; do not mock away the broker boundary.
- Verify ordering only where the key guarantees it.

## Constraints

- Do not add Kafka, a schema registry, or a broker to Docker Compose without explicit authorization.
- Do not introduce eventual consistency where a synchronous operation is required.
- Document the event contract, delivery guarantee, and failure handling before implementation.
