#Requires -Version 5.1
[CmdletBinding()]
param(
    [switch] $Live,
    [switch] $Local,
    [string] $ProjectName = 'cloudops'
)

$ErrorActionPreference = 'Stop'
$composeDir = Join-Path $PSScriptRoot '..\docker-compose\default'
$base = @('-p', $ProjectName, '-f', (Join-Path $composeDir 'docker-compose.yml'))
$localOverlay = @('-f', (Join-Path $composeDir 'docker-compose.local.yml'))
$supportPorts = @{ postgres = 5432; 'deployment-db' = 5433; eurekaserver = 8070 }
$databases = @(
    @{ Service = 'postgres'; Name = 'projectDb'; Volume = 'pgdata'; Client = 'projectservice' }
    @{ Service = 'deployment-db'; Name = 'deploymentDb'; Volume = 'deployment-pgdata'; Client = 'deploymentservice' }
)

foreach ($includeLocal in @($false, $true)) {
    $compose = $base
    if ($includeLocal) { $compose += $localOverlay }
    $json = & docker compose @compose config --format json
    if ($LASTEXITCODE -ne 0) { throw 'Compose configuration could not be rendered.' }
    $model = $json | Out-String | ConvertFrom-Json
    $services = $model.services
    if ($model.networks.'cloudops-net'.driver -ne 'bridge' -or $model.networks.'cloudops-net'.internal) {
        throw 'cloudops-net must use a bridge with outbound connectivity.'
    }

    foreach ($service in $services.PSObject.Properties) {
        $ports = @($service.Value.ports | Where-Object { $_ })
        switch ($service.Name) {
            'gateway' {
                if ($ports.Count -ne 1 -or $ports[0].published -ne '8071' -or
                    $ports[0].target -ne 8071 -or $ports[0].host_ip -or $ports[0].protocol -ne 'tcp') {
                    throw 'Gateway must publish TCP 8071 on all host addresses.'
                }
            }
            default {
                $port = $supportPorts[$service.Name]
                if ($includeLocal -and $service.Name -eq 'configserver') { $port = 8888 }
                if ($port) {
                    $targetPort = if ($service.Name -eq 'deployment-db') { 5432 } else { $port }
                    if ($ports.Count -ne 1 -or $ports[0].published -ne [string] $port -or
                        $ports[0].target -ne $targetPort -or $ports[0].host_ip -ne '127.0.0.1' -or
                        $ports[0].protocol -ne 'tcp') {
                        throw "$($service.Name) must publish only its expected loopback port."
                    }
                } elseif ($ports.Count -ne 0) {
                    throw "$($service.Name) must have no published ports."
                }
            }
        }
    }
    foreach ($business in @{ projectservice = '8080'; deploymentservice = '8083' }.GetEnumerator()) {
        $service = $services.($business.Key)
        if ($service.expose -notcontains $business.Value -or $service.container_name -or
            $null -eq $service.networks.PSObject.Properties['cloudops-net'] -or $service.network_mode) {
            throw "$($business.Key) must expose its container port on cloudops-net and support replicas."
        }
    }
    $expectedProfile = if ($includeLocal) { 'local' } else { 'default' }
    if ($services.deploymentservice.environment.SPRING_PROFILES_ACTIVE -ne $expectedProfile) {
        throw 'Deployment GraphQL development resolvers must be enabled only by the local overlay.'
    }

    if ($null -ne $services.PSObject.Properties['deployment-db-init']) {
        throw 'The separate deployment database must initialize without a one-shot service.'
    }
    foreach ($database in $databases) {
        $server = $services.($database.Service)
        $application = $services.($database.Client)
        $dataVolume = @($server.volumes | Where-Object { $_.target -eq '/var/lib/postgresql/data' })
        $jdbcUrl = "jdbc:postgresql://$($database.Service):5432/$($database.Name)"
        if ($server.container_name -cne $database.Name -or $server.environment.POSTGRES_DB -cne $database.Name -or
            $null -eq $server.networks.PSObject.Properties['cloudops-net'] -or
            $dataVolume.Count -ne 1 -or $dataVolume[0].type -ne 'volume' -or
            $dataVolume[0].source -ne $database.Volume -or
            $application.environment.SPRING_DATASOURCE_URL -cne $jdbcUrl -or
            $application.depends_on.($database.Service).condition -ne 'service_healthy') {
            throw "$($database.Client) must use its own healthy PostgreSQL container and named data volume."
        }
    }
}
Write-Host 'PASS: Base and local Compose port policy and database configuration.'

if ($Live) {
    $compose = $base
    if ($Local) { $compose += $localOverlay }
    $dashboard = Invoke-WebRequest -UseBasicParsing 'http://127.0.0.1:8070/' -TimeoutSec 10
    if ($dashboard.StatusCode -ne 200 -or $dashboard.Content -notmatch 'Eureka') {
        throw 'Eureka must serve its dashboard on the host loopback port.'
    }
    Write-Host 'PASS: Eureka dashboard is reachable from the host.'

    foreach ($database in $databases) {
        $port = $supportPorts[$database.Service]
        if (-not (Test-NetConnection -ComputerName 127.0.0.1 -Port $port -InformationLevel Quiet -WarningAction SilentlyContinue)) {
            throw "$($database.Name) must accept host TCP connections on port $port."
        }
        $name = 'SELECT current_database();' | & docker compose @compose exec -T $database.Service sh -ec `
            'PGPASSWORD="$POSTGRES_PASSWORD" exec psql -X -w -At -v ON_ERROR_STOP=1 -h 127.0.0.1 -U "$POSTGRES_USER" -d "$POSTGRES_DB"'
        if ($LASTEXITCODE -ne 0 -or $name -cne $database.Name) {
            throw "Expected $($database.Name) to accept PostgreSQL queries over TCP."
        }
        Write-Host "PASS: $($database.Name) accepts host TCP connections and PostgreSQL queries."
    }
    foreach ($service in 'projectservice', 'deploymentservice') {
        $ids = & docker compose @compose ps -q $service
        if ($LASTEXITCODE -ne 0 -or -not $ids) { throw "$service is not running." }
        foreach ($id in $ids) {
            $bindings = & docker inspect --format '{{json .HostConfig.PortBindings}}' $id
            if ($LASTEXITCODE -ne 0 -or $bindings -notin @('{}', 'null')) {
                throw "$service has published container ports, or Docker inspection failed."
            }
        }
    }
    $gateway = 'http://127.0.0.1:8071'
    $org = [guid]::NewGuid()
    $null = Invoke-RestMethod "$gateway/projectservice/api/v1/project/getAll?organizationId=$org" -TimeoutSec 10
    $response = Invoke-RestMethod "$gateway/deploymentservice/graphql" -Method Post -TimeoutSec 10 `
        -Headers @{ 'X-Organization-Id' = "$org"; Accept = 'application/graphql-response+json' } `
        -ContentType 'application/json' -Body (@{
            query = 'query ($id: ID!) { deployments(projectId: $id) { totalElements } }'
            variables = @{ id = [guid]::NewGuid().ToString() }
        } | ConvertTo-Json -Compress)
    if ($Local) {
        if ($response.errors -or $null -eq $response.data.deployments.totalElements) {
            throw 'Deployment GraphQL query failed.'
        }
        $status = '{"query":"{ __typename }"}' | & curl.exe --silent --show-error --output NUL --write-out '%{http_code}' `
            --max-time 10 -H 'Content-Type: application/json' -H 'Accept: application/graphql-response+json' `
            --data-binary '@-' "$gateway/deploymentservice/graphql"
        if ($LASTEXITCODE -ne 0 -or $status -ne '400') {
            throw 'Deployment GraphQL should reject a request without an organization header.'
        }
    } elseif (-not $response.errors -or $null -ne $response.data.deployments) {
        throw 'The base configuration must keep Deployment GraphQL development resolvers disabled.'
    }
    foreach ($path in '/actuator/health', '/projectservice/actuator/health', '/deploymentservice/actuator/health',
                      '/eurekaserver/eureka/apps', '/configserver/gateway/default') {
        $status = & curl.exe --silent --show-error --output NUL --write-out '%{http_code}' --max-time 10 "$gateway$path"
        if ($LASTEXITCODE -ne 0 -or $status -ne '404') { throw "Gateway should return 404 for $path." }
    }
    Write-Host 'PASS: Live business routes, unpublished ports, and blocked management paths.'
    $listening = @(foreach ($port in 8080, 8083) {
        if (Test-NetConnection -ComputerName localhost -Port $port -InformationLevel Quiet -WarningAction SilentlyContinue) {
            $port
        }
    })
    if ($listening.Count -gt 0) { throw "Host ports accepting connections: $($listening -join ', ')." }
    Write-Host 'PASS: Host connections on 8080 and 8083 are blocked.'
}
