---
name: identity-security
description: Use when implementing or reviewing CloudOps authentication and authorization with Spring Security, JWT resource servers, Keycloak/OIDC, multi-tenant isolation, OWASP API risks, or secret handling. Authentication is not yet confirmed in the repository.
---

# Identity and application security

Authentication and tenant authorization are not yet confirmed in the current implementation. Do not add Spring Security, Keycloak, or token validation unless the user authorizes the feature. This skill defines the target rules and the tests that must accompany them.

## Target model

- Keycloak is the OIDC identity provider (planned); the Gateway validates tokens and each service still enforces its own authorization.
- Services act as OAuth2 resource servers and validate signature, issuer, audience, and expiry.
- Derive the caller identity from the verified token. Never trust a client-supplied user or organization ID.
- Organization membership and resource ownership are checked server-side for every operation. UUIDs are not authorization.

## OWASP API risks to check

- Broken object-level authorization (cross-organization access).
- Broken authentication (missing, invalid, expired, or wrong-audience tokens).
- Excessive data exposure (return DTOs, never entities or secrets).
- Mass assignment (bind only allowed fields; reject unknown ones).
- SSRF when handling repository URLs or remote integrations; allowlist destinations and validate redirects.
- Rate limiting and resource exhaustion on public endpoints.

## Secrets

- Never hardcode credentials, tokens, or connection strings with passwords.
- Never log tokens or `.env` values.
- The `envsitter-guard` plugin blocks reading/editing protected `.env*` files; use `envsitter_keys`/`envsitter_*` tools to inspect keys without values.
- Config Server holds non-secret configuration only; secrets come from environment or an approved secret store.
- Do not create fake production authentication to make tests pass.

## Required tests (when auth exists)

- Missing token is rejected (401).
- Invalid or malformed token is rejected (401).
- Expired token is rejected (401).
- Wrong issuer/audience is rejected.
- Cross-organization access is rejected (403 or 404 by policy) and does not leak existence.
- Authorized access to own resources succeeds.

## Constraints

- Do not bypass authorization to make a test or demo easier.
- Do not expose internal exceptions or stack traces to clients.
- Flag missing authorization on a resource operation as a release blocker.
