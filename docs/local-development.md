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

The build stage uses `maven:3.9-eclipse-temurin-17` to compile and package the module. The runtime stage uses `eclipse-temurin:17-jre-jammy`, which includes `curl` for the Compose health checks, and runs the application as a non-root user.

The Compose services reference these Dockerfiles through `build:` sections. Images are tagged with the names above and are built locally; they are never pushed.

## Prerequisites

- Docker Desktop with Docker Compose v2 or newer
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
.\scripts\cloudops.ps1 config
```

Extra arguments after `up`, `start`, or `restart` are forwarded to `docker compose up`. Extra arguments after `stop`, `down`, `ps`, or `logs` are forwarded to that Compose command.

`up` builds every application image first, then starts the stack. `build` only builds and verifies. `start` and `restart` never rebuild.

`start` and `restart` use `docker compose up -d` after stopping containers. This preserves `depends_on` health ordering, so Config Server is healthy before Eureka, Project Service, and Gateway start.

`down` refuses `-v`/`--volumes` so PostgreSQL data is not removed. `--build` is rejected by `up`, `start`, and `restart` because `up`/`build` already handle image builds.

## Direct Docker Compose usage

The Compose file can be used directly:

```powershell
docker compose -f docker-compose/default/docker-compose.yml build
docker compose -f docker-compose/default/docker-compose.yml up -d
```

`docker compose up -d` builds an application image when it is missing. Use `--build` when source has changed and you want to rebuild explicitly:

```powershell
docker compose -f docker-compose/default/docker-compose.yml up -d --build
```

## Raw Docker builds

If you prefer to build a single image without the wrapper:

```powershell
docker build -t yassinandkingo/configserver:latest configServer
docker build -t yassinandkingo/eurekaserver:latest eurekaServer
docker build -t yassinandkingo/gateway:latest gateway
docker build -t yassinandkingo/projectservice:latest projectService
```

Each module has a `.dockerignore` that excludes `target/`, IDE files, and the Maven wrapper files from the build context.

## Startup order

`docker-compose/default/docker-compose.yml` enforces:

1. `postgres`, `configserver`, and `eurekaserver` start and pass their health checks.
2. `projectservice` waits for PostgreSQL, Config Server, and Eureka.
3. `gateway` waits for Config Server and Eureka.

Config Server mounts `cloudOps-configs/` read-only at `/config-repo`. PostgreSQL data is stored in the named volume `cloudops_pgdata`.

## Horizontal scaling

`projectservice` has no fixed `container_name` and publishes no host port (it only uses `expose: 8080`). Replicas therefore do not conflict, share the same image and PostgreSQL database, and register with Eureka using a unique instance ID based on the container hostname. The Gateway resolves `lb://PROJECTSERVICE` through Spring Cloud LoadBalancer.

Scale with:

```powershell
.\scripts\cloudops.ps1 up -d --scale projectservice=2
```

The script forwards `--scale` unchanged.

## Verification examples

```powershell
docker compose -f docker-compose/default/docker-compose.yml ps
Invoke-RestMethod http://localhost:8888/projectService/default
Invoke-RestMethod http://localhost:8070/eureka/apps -Headers @{ Accept = 'application/json' }
Invoke-WebRequest 'http://localhost:8071/projectservice/api/v1/project/getAll?organizationId=00000000-0000-0000-0000-000000000000'
docker compose -f docker-compose/default/docker-compose.yml logs -f projectservice
```

## Limitations

- Do not use raw `docker compose restart`: it restarts containers in parallel without health ordering, so services can exit while Config Server is still starting. Use `.\scripts\cloudops.ps1 restart`.
- Image builds skip tests (`-DskipTests`). Run `.\mvnw.cmd -B verify` in each module or the CI workflow for verification.
- The first build downloads Maven dependencies and base images; later builds reuse Docker layer caches.
- Application images are local-only. Build them before starting the stack if the images are absent.
- Scaling is supported for `projectservice`. Other services use fixed container names and are not scaled in this workflow.
