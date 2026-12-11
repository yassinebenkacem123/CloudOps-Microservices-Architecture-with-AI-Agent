# Local development with Docker Compose and Dockerfiles

This document describes the implemented local workflow for the CloudOps stack.

## How the images are built

Each application module has a multi-stage Dockerfile:

| Module | Dockerfile | Local image |
| --- | --- | --- |
| `configServer` | `configServer/Dockerfile` | `yassinandkingo/configserver:latest` |
| `eurekaServer` | `eurekaServer/Dockerfile` | `yassinandkingo/eurekaserver:latest` |
| `gateway` | `gateway/Dockerfile` | `yassinandkingo/gateway:latest` |
| `projectService` | `projectService/Dockerfile` | `yassinandkingo/projectservice:latest` |
| `deploymentService` | `deploymentService/Dockerfile` | `yassinandkingo/deploymentservice:latest` |

The build stage uses `maven:3.9-eclipse-temurin-17` to compile and package the module. The runtime stage uses `eclipse-temurin:17-jre-jammy`, which includes `curl` for the Compose health checks, and runs the application as a non-root user.

The Compose services reference these Dockerfiles through `build:` sections. Images are tagged with the names above and are built locally; they are never pushed.

## Prerequisites

- Docker Desktop with Docker Compose v2 or newer and Docker Engine 28 or newer for loopback-only port publishing
- Internet access for the first image build (Maven dependencies and base images)
- Windows PowerShell 5.1 or PowerShell 7+ for the optional wrapper

Java and Maven are not required on the host; the Dockerfile build stage installs its own JDK and Maven.

## Commands

Run from the repository root:

```powershell
# Build all application images from their Dockerfiles and verify the tags
.\scripts\cloudops.ps1 build

# Build, then create/start the full stack
.\scripts\cloudops.ps1 up -d

# Run two Project Service replicas (load-balancer testing)
.\scripts\cloudops.ps1 up -d --scale projectservice=2

# Lifecycle commands delegate to Docker Compose without rebuilding
.\scripts\cloudops.ps1 stop
.\scripts\cloudops.ps1 start
.\scripts\cloudops.ps1 restart
.\scripts\cloudops.ps1 down
.\scripts\cloudops.ps1 ps
.\scripts\cloudops.ps1 logs -f

# Validate the rendered Compose configuration
.\scripts\cloudops.ps1 config -q
```

Extra arguments after `up`, `start`, or `restart` are forwarded to `docker compose up`. Extra arguments after `stop`, `down`, `ps`, or `logs` are forwarded to that Compose command.

`up` builds every application image first, then starts the stack. `build` only builds and verifies. `start` and `restart` never rebuild.

`start` and `restart` use `docker compose up -d` after stopping containers. This preserves `depends_on` health ordering, so Config Server is healthy before Eureka, Project Service, and Gateway start.

`down` refuses `-v`/`--volumes` so PostgreSQL data is not removed. `--build` is rejected by `up`, `start`, and `restart` because `up`/`build` already handle image builds.

## Direct Docker Compose usage

The base Compose file publishes Gateway port `8071` and binds the following ports to `127.0.0.1` for tools running on the Docker host.

| Service | Host | Port | Database name |
| --- | --- | --- | --- |
| Eureka | `127.0.0.1` | `8070` | |
| Project PostgreSQL | `127.0.0.1` | `5432` | `projectDb` |
| Deployment PostgreSQL | `127.0.0.1` | `5433` | `deploymentDb` |

Open the [Eureka dashboard](http://localhost:8070/) in a browser. For SQLelectron, select PostgreSQL and use the host, port, database name, and credentials for the corresponding database.

```powershell
docker compose -f docker-compose/default/docker-compose.yml build
docker compose -f docker-compose/default/docker-compose.yml up -d --wait
```

The PowerShell wrapper includes the local overlay, which also binds Config Server on `8888` to `127.0.0.1` and binds Deployment Service's application listener to container port `8083`. Deployment GraphQL resolvers and the organization header check are active in every profile. Use this overlay on trusted development hosts. Use both files to get the wrapper behavior from Compose directly.

```powershell
$local = @('-f', 'docker-compose/default/docker-compose.yml', '-f', 'docker-compose/default/docker-compose.local.yml')
docker compose @local up -d --build --wait
docker compose @local up -d --force-recreate gateway
```

If an existing `cloudops_cloudops-net` was created with different settings, use `.\scripts\cloudops.ps1 down` followed by `.\scripts\cloudops.ps1 up -d --wait` to recreate the network while preserving the PostgreSQL volume.

## Raw Docker builds

If you prefer to build a single image without the wrapper:

```powershell
docker build -t yassinandkingo/configserver:latest configServer
docker build -t yassinandkingo/eurekaserver:latest eurekaServer
docker build -t yassinandkingo/gateway:latest gateway
docker build -t yassinandkingo/projectservice:latest projectService
docker build -t yassinandkingo/deploymentservice:latest deploymentService
```

## Startup order

`docker-compose/default/docker-compose.yml` enforces:

1. The `projectDb` and `deploymentDb` PostgreSQL containers and Config Server start independently. Eureka waits for Config Server.
2. Each business service waits for its own PostgreSQL database to accept queries, and for Config Server and Eureka to become healthy.
3. `gateway` waits for Config Server and Eureka.

Config Server mounts `cloudOps-configs/` read-only at `/config-repo`. The `postgres` Compose service runs the `projectDb` container with the existing `cloudops_pgdata` volume. The `deployment-db` Compose service runs the `deploymentDb` container with a separate `cloudops_deployment-pgdata` volume. PostgreSQL creates each database when its volume is first initialized.

On an upgrade from the shared PostgreSQL container, any legacy `deploymentDb` data stays in `cloudops_pgdata`. If that data is needed, back up and restore the legacy database into the new container before restarting Deployment Service. The previous one-shot initializer exits successfully with status `Exited (0)` and may still appear in Docker Desktop as a stopped container.

```powershell
.\scripts\cloudops.ps1 up -d --wait
.\scripts\cloudops.ps1 ps -a
.\scripts\cloudops.ps1 logs postgres deployment-db
```

## Gateway network boundary

The previous committed Compose configuration published Gateway alongside Config Server, Eureka, and PostgreSQL, and enabled automatic discovery routes. Deployment Service ran separately in the host development workflow.

```mermaid
flowchart LR
    Client -->|8071| Gateway
    Client -->|8888| Config[Config Server]
    Client -->|8070| Eureka
    Client -->|5432| Postgres[(PostgreSQL)]
    Gateway -->|Explicit and discovery routes| Project[Project Service]
    IDE[Host-local development] -->|8082| Deployment[Deployment Service]
```

The base Compose configuration now uses one user-defined `cloudops-net` bridge. Compose normally names it `cloudops_cloudops-net`, using the project name as the prefix.

```mermaid
flowchart LR
    Client -->|8071| Gateway
    subgraph cloudops-net
        Gateway -->|Eureka and LoadBalancer| Project[Project Service 8080]
        Gateway -->|Eureka and LoadBalancer| Deployment[Deployment Service 8083]
        Deployment -->|OpenFeign PROJECTSERVICE| Project
        Gateway --> Config[Config Server]
        Gateway --> Eureka
        Project --> Config
        Project --> Eureka
        Deployment --> Config
        Deployment --> Eureka
        Project --> ProjectDB[(projectDb)]
        Deployment --> DeploymentDB[(deploymentDb)]
    end
    Deployment -->|Outbound HTTPS| Providers[Git providers and registries]
```

Docker's bridge firewall and default NAT block unsolicited external traffic to unpublished ports. `expose` documents the container ports. The bridge keeps outbound connections available and gives each business container a single reachable IP to advertise to Eureka. Each replica has a hostname-based instance ID. The Gateway keeps the existing Project REST routes and forwards `POST /deploymentservice/graphql` to `/graphql`. Automatic discovery routes are disabled. The Gateway health check uses its own container loopback listener on `8072`. [Docker port publishing](https://docs.docker.com/engine/network/port-publishing/)

Both business services share the bridge with supporting services. A peer container or Docker host administrator can reach private addresses. Network isolation does not authenticate callers or establish organization membership. Before Internet exposure, add TLS, verified OIDC identity, resource-level authorization in each service, and a service identity for sensitive Feign calls. Replace local PostgreSQL defaults with managed secrets and least-privilege database roles.

### IntelliJ IDEA

Applications started from IntelliJ listen on the host, where Compose port mappings have no effect on their HTTP listeners. Set `SPRING_DATASOURCE_URL=jdbc:postgresql://127.0.0.1:5433/deploymentDb` when running Deployment Service from IntelliJ against Compose. For host-only debugging, bind to `127.0.0.1` with `SERVER_ADDRESS` and set `SERVER_PORT=8082`. Run dependent business applications and the Gateway on the host if they need to reach host-loopback registrations. A container's loopback address refers to that container. Stop host-run business applications before using Docker to verify direct access is blocked.

## Horizontal scaling

`projectservice` has no fixed `container_name` and publishes no host port (it only uses `expose: 8080`). Replicas therefore do not conflict, share the same image and PostgreSQL database, and register with Eureka using a unique instance ID based on the container hostname. The Gateway resolves `lb://PROJECTSERVICE` through Spring Cloud LoadBalancer.

Scale with:

```powershell
.\scripts\cloudops.ps1 up -d --scale projectservice=2
```

The script forwards `--scale` unchanged.

## Verification examples

```powershell
$local = @('-f', 'docker-compose/default/docker-compose.yml', '-f', 'docker-compose/default/docker-compose.local.yml')
docker compose @local config -q
docker compose @local ps
docker network inspect cloudops_cloudops-net
.\scripts\verify-gateway-network.ps1 -Live -Local
Invoke-RestMethod http://localhost:8070/eureka/apps -Headers @{ Accept = 'application/json' }
docker compose @local exec -T deploymentservice curl -fsS http://configserver:8888/actuator/health
```

The verification script checks the rendered port policy in both configurations, inspects business container bindings, and makes read-only Project REST and Deployment GraphQL requests. After scaling Project Service, check for two distinct `UP` Eureka instances. The GraphQL history query uses a generated organization UUID in `X-Organization-Id`. To verify a successful Feign call, run the trigger operation from the [Deployment Service fixtures](../deploymentService/README.md) with dedicated project, repository, and environment records in a test database.

## Limitations

- Do not use raw `docker compose restart`: it restarts containers in parallel without health ordering, so services can exit while Config Server is still starting. Use `.\scripts\cloudops.ps1 restart`.
- Image builds skip tests (`-DskipTests`). Run `.\mvnw.cmd -B verify` in each module or the CI workflow for verification.
- The first build downloads Maven dependencies and base images; later builds reuse Docker layer caches.
- Application images are local-only. Build them before starting the stack if the images are absent.
- Project Service and Deployment Service have no fixed container names. This workflow uses Project Service replicas to verify load balancing.
