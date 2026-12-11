# Deployment Service GraphQL verification

## Local setup

1. Start the existing Config Server, Eureka Server, Project Service, and Gateway on the host. Give Deployment Service a separate local PostgreSQL database.
2. In the Deployment Service shell set `SPRING_CLOUD_CONFIG_ENABLED=false`, `SERVER_ADDRESS=127.0.0.1`, `SERVER_PORT=8082`, `SPRING_DATASOURCE_URL`, `SPRING_DATASOURCE_USERNAME`, `SPRING_DATASOURCE_PASSWORD`, `SPRING_JPA_HIBERNATE_DDL_AUTO=update`, and `EUREKA_CLIENT_SERVICEURL_DEFAULTZONE=http://localhost:8070/eureka/`. Use `update` only for a dedicated local database. Disable Config Server only when it is not running locally; otherwise leave it enabled and let it supply the port.
3. Start Deployment Service with `.\mvnw.cmd spring-boot:run` from this module. In Postman use POST `http://localhost:8082/graphql` first. After Eureka shows `DEPLOYMENTSERVICE`, a host-run Gateway can forward POST `http://localhost:8071/deploymentservice/graphql` via its explicit route. For the Docker workflow, use the Gateway URL from the start. See [local development](../docs/local-development.md).
4. Set `Content-Type: application/json`, `Accept: application/graphql-response+json`, and `X-Organization-Id: {{organizationId}}`. In Postman choose **Body → GraphQL**, select one operation, and provide its variables as JSON. Treat the organization header and temporary `dev-user` identity as local fixtures. Local mode binds to loopback.

Use an active project in the organization selected by the header, an environment under that project, and a configured GitHub repository. To create fixtures through the existing Project Service Gateway route, use the following requests and capture the returned IDs. The organization UUID in this table is an example fixture.

| Request under `http://localhost:8071/projectservice` | JSON body |
| --- | --- |
| POST `/api/v1/project/create` | `{"name":"Deployment demo","slug":"deployment-demo","organizationId":"3a82ca60-f01d-4b8d-8be7-1c8923ed1a01"}` |
| POST `/api/v1/projects/{{projectId}}/environments` | `{"name":"Staging","type":"STAGING","branch":"main","autoDeploy":false}` |
| PUT `/api/v1/projects/{{projectId}}/repository` | `{"repositoryUrl":"https://github.com/octocat/Hello-World","gitProvider":"GITHUB","defaultBranch":"main"}` |

## GraphQL operations

Use `projectId` and `environmentId` from the fixture above. Use the `deploymentId` returned by **Trigger** for **GetDeployment**, **GetSteps**, **GetLogs**, and **Cancel**. A recently triggered attempt is eligible for cancellation. For **Retry**, use the ID of a `FAILED` attempt. The PostgreSQL workflow test creates that fixture through the internal transition API. In a disposable local database you can also seed it with the SQL below, substituting your persisted project and environment IDs and header organization UUID.

~~~sql
INSERT INTO deployments (
    deployment_id, organization_id, project_id, environment_id, branch, commit_sha,
    created_by, status, created_at, started_at, finished_at, version
) VALUES (
    gen_random_uuid(), '<organization-uuid>', '<project-uuid>', '<environment-uuid>', 'main',
    repeat('a', 40), 'dev-fixture', 'FAILED', now(), now(), now(), 0
)
RETURNING deployment_id;
~~~

~~~graphql
mutation Trigger($projectId: ID!, $environmentId: ID!) {
  triggerDeployment(input: {projectId: $projectId, environmentId: $environmentId, branch: "main"}) {
    deploymentId
    status
    createdAt
  }
}

query GetDeployment($id: ID!) {
  deployment(id: $id) { deploymentId status branch commitSha startedAt finishedAt }
}

query GetHistory($projectId: ID!) {
  deployments(projectId: $projectId, page: 0, size: 20) {
    content { deploymentId status createdAt }
    totalElements
    hasNext
  }
}

query GetSteps($id: ID!) {
  deployment(id: $id) {
    steps { deploymentStepId name stepOrder status startedAt finishedAt }
  }
}

query GetLogs($id: ID!) {
  deployment(id: $id) {
    logs(page: 0, size: 50) {
      content { deploymentLogId level message timestamp }
      totalElements
      hasNext
    }
  }
}

mutation Cancel($id: ID!) {
  cancelDeployment(id: $id) { deploymentId status finishedAt }
}

mutation Retry($id: ID!) {
  retryDeployment(id: $id) { deploymentId status commitSha }
}
~~~

Check both HTTP status and `errors[].extensions.code`. Resolver errors can arrive with HTTP 200. Missing or invalid organization headers return HTTP 400 with the GraphQL response media type and HTTP 200 with legacy JSON.

## Service boundaries and transactions

~~~mermaid
sequenceDiagram
    participant Client
    participant Gateway
    participant GraphQL as Deployment GraphQL
    participant Project as Project Service
    participant DB as Deployment PostgreSQL
    Client->>Gateway: Trigger or retry with local organization header
    Gateway->>GraphQL: Forward GraphQL request
    opt Retry
        GraphQL->>DB: Read scoped failed attempt and end read transaction
    end
    GraphQL->>Project: Feign via Eureka and LoadBalancer
    Note over GraphQL,Project: Read scoped project, environment, and repository
    alt Valid resources
        GraphQL->>DB: Begin transaction, insert PENDING attempt, five steps, and INFO log
        DB-->>GraphQL: Commit new attempt
        GraphQL-->>Gateway: Return new attempt
    else Missing, ineligible, or unavailable
        GraphQL-->>Gateway: Structured GraphQL error
    end
    Gateway-->>Client: GraphQL response
~~~

The creation transaction starts after remote validation. Project Service and Deployment Service own different databases, so eligibility reflects the state observed during validation. Cancellation updates the parent, pending steps, and audit log in one transaction. Repeating a completed cancellation returns the same result. Concurrent updates can return `CONFLICT`. Worker step transitions participate in the parent version check.

Retry creates a new attempt and pins the original commit hash if already resolved. When the original has no hash, the next worker must resolve the branch before entering `BUILDING`. Each accepted retry request creates a separate attempt. Keep worker log messages application-authored and pass only allowlisted public details.

History uses a descending creation timestamp and deployment ID. Logs use an ascending timestamp and log ID. Requests for nested fields on a history page currently perform separate reads per deployment. The local tenant header provides a scoping input and must be replaced by verified tenant membership before enabling access outside isolated development.
