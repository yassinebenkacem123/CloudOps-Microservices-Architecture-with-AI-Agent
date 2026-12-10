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
$supportPorts = @{ postgres = 5432; configserver = 8888; eurekaserver = 8070 }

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
                if ($includeLocal -and $port) {
                    if ($ports.Count -ne 1 -or $ports[0].published -ne [string] $port -or
                        $ports[0].target -ne $port -or $ports[0].host_ip -ne '127.0.0.1' -or
                        $ports[0].protocol -ne 'tcp') {
                        throw "$($service.Name) must publish only its loopback management port."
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

    $dbInit = $services.'deployment-db-init'
    if ($services.deploymentservice.depends_on.'deployment-db-init'.condition -ne 'service_completed_successfully' -or
        $dbInit.depends_on.postgres.condition -ne 'service_healthy' -or
        $dbInit.image -ne $services.postgres.image -or
        $null -eq $dbInit.networks.PSObject.Properties['cloudops-net']) {
        throw 'Deployment Service must wait for database setup on the healthy PostgreSQL server.'
    }
    $dataVolume = @($services.postgres.volumes | Where-Object { $_.target -eq '/var/lib/postgresql/data' })
    $sqlMount = @($dbInit.volumes | Where-Object { $_.target -eq '/init-deployment-db.sql' })
    if ($dataVolume.Count -ne 1 -or $dataVolume[0].source -ne 'pgdata' -or
        $sqlMount.Count -ne 1 -or $sqlMount[0].type -ne 'bind' -or -not $sqlMount[0].read_only -or
        -not (Test-Path -LiteralPath $sqlMount[0].source -PathType Leaf) -or
        $services.deploymentservice.environment.SPRING_DATASOURCE_URL -ne 'jdbc:postgresql://postgres:5432/deploymentDb') {
        throw 'Deployment database setup must use the existing PostgreSQL volume and a read-only SQL file.'
    }
}
Write-Host 'PASS: Base and local Compose port policy and deployment database configuration.'

if ($Live) {
    $compose = $base
    if ($Local) { $compose += $localOverlay }
    $database = 'SELECT current_database();' | & docker compose @compose exec -T postgres sh -ec `
        'exec psql -X -At -v ON_ERROR_STOP=1 -U "$POSTGRES_USER" -d deploymentDb'
    if ($LASTEXITCODE -ne 0 -or $database -ne 'deploymentDb') {
        throw 'Expected deploymentDb to accept PostgreSQL queries.'
    }
    Write-Host 'PASS: deploymentDb accepts PostgreSQL queries.'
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
