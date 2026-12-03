# CloudOps engineering instructions
Read `.agents/context/current-state.md`, `project-overview.md`, `architecture.md`, and `technology-stack.md` before changing code. Inspect actual source, build files and configuration; repository evidence overrides descriptive context. Read all applicable `.agents/rules/` (including `ci-cd.md`) and the relevant skill (e.g., `github-actions`) and workflow before implementation. Never treat future architecture as implemented.

## Mandatory delivery contract
- Make the smallest coherent change; preserve existing conventions and public contracts unless explicitly authorized.
- Every new or changed behavior requires unit tests and applicable integration tests in the same change. Bug fixes require regression tests. For non-executable changes explain why tests are not applicable; never silently omit them.
- Test success, invalid input, missing resources, conflicts and authorization boundaries where applicable. Do not weaken existing tests or mock away the integration boundary.
- Run targeted tests, then the affected module verification lifecycle. Report exact commands, outcomes, and unexecuted checks. Never claim tests passed without execution.
- Do not introduce Flyway, GraphQL, Kafka, Keycloak or infrastructure changes merely because they are planned. Current focus is direct Project REST CRUD; gateway/load balancing follows.
- Never commit secrets, bypass authorization, delete data, push changes or deploy without authorization. Ask before destructive or broad architectural changes.
- Finish using `.agents/checklists/definition-of-done.md` and report assumptions, limitations, and remaining risks.

## Architecture and code quality
- Keep services loosely coupled and each class focused on a single responsibility.
- Each service owns its data. Use a separate database per service when the services have independent ownership; do not share business tables.
- Define explicit API contracts. Use request/response DTOs, consistent naming, and backward-compatible changes. Do not leak persistence entities.
- The Gateway handles routing and cross-cutting edge concerns only. Never put business logic in the Gateway.
- Use constructor injection, validate at boundaries (`@Valid`), and return consistent error responses. Do not swallow exceptions.
- Do not add dependencies without a demonstrated need and compatibility with the module's Spring Boot line. Check with Context7 when unsure.
- Never hardcode secrets, credentials, tokens, or environment-specific URLs.
- Derive the authenticated user and tenant from a verified token, never from client-supplied IDs. Flag missing ownership/tenant checks as a defect.
- Do not modify unrelated services in the same change. Document architecture decisions (context, options, trade-offs, consequences).
- Read the actual POMs before assuming versions: `configServer` and `eurekaServer` use Spring Boot 4.1.2 / Spring Cloud 2025.1.4; `gateway` and `projectService` use Spring Boot 3.3.5 / Spring Cloud 2023.0.3.

## Mandatory testing policy
Every feature or behavior change must follow these steps:
1. Understand the intended behavior and acceptance criteria.
2. Identify the affected modules, existing tests, and applicable `.agents/rules/`.
3. Add or update unit tests for the changed logic.
4. Add integration tests for the real boundaries involved (Spring context, HTTP, PostgreSQL via Testcontainers) without mocking the boundary away.
5. Cover failure scenarios: invalid input, missing resource, conflict, unauthorized access, cross-organization access, downstream failure, and duplicate/idempotent operations where relevant.
6. Run the targeted tests for the affected module.
7. Run the affected module's full verification lifecycle (validate/compile/test/package as configured).
8. Run applicable build, Compose, or frontend verification when those layers changed.
9. Report the exact commands, pass/fail counts, and any check that could not be executed.
10. Never consider work complete while a test fails. Fix the cause or report the blocker honestly; do not weaken, skip, or delete tests.

## Security and secrets
- Never read, print, log, or commit `.env` values or credentials. The `envsitter-guard` plugin protects `.env*` files; use `envsitter_*` tools to inspect keys without values.
- Keep secrets in environment variables or an approved secret store. Config Server holds non-secret configuration only.
- Do not bypass authentication or authorization to make a demo or test pass.
- Treat missing authorization on a write operation, exposed secrets, and unsafe deserialization as release blockers.

## Tooling
- Use Context7 (`use context7`) for current library and API documentation when behavior or compatibility is uncertain.
- Load the relevant skill before implementation; use the specialized agents (`.opencode/agents/`) for architecture, backend, distributed systems, testing, security, DevOps, and review.
- Setup, installed plugins, validation results, and limitations are documented in `docs/opencode-setup.md`.
