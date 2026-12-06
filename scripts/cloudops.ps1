#Requires -Version 5.1
<#
.SYNOPSIS
    Builds the CloudOps Spring Boot images from Dockerfiles and controls the
    local Docker Compose stack.

.DESCRIPTION
    Each application module has its own multi-stage Dockerfile. Docker Compose
    builds those images from source and tags them with the names referenced by
    the Compose services.

    Application images are built locally and are never pushed. PostgreSQL is
    pulled from its official registry when it is not present locally.

.EXAMPLES
    .\scripts\cloudops.ps1 build
    .\scripts\cloudops.ps1 up -d
    .\scripts\cloudops.ps1 up -d --scale projectservice=2
    .\scripts\cloudops.ps1 ps
    .\scripts\cloudops.ps1 logs -f
    .\scripts\cloudops.ps1 stop
    .\scripts\cloudops.ps1 start
    .\scripts\cloudops.ps1 restart
    .\scripts\cloudops.ps1 down
#>

Set-StrictMode -Version Latest
$ErrorActionPreference = 'Stop'

$script:Root = (Resolve-Path -LiteralPath (Join-Path $PSScriptRoot '..')).Path
$script:ComposeFile = Join-Path $script:Root 'docker-compose\default\docker-compose.yml'
$script:LocalComposeFile = Join-Path $script:Root 'docker-compose\default\docker-compose.local.yml'

$script:ModuleImages = @(
    [pscustomobject]@{ Module = 'configServer'; Image = 'yassinandkingo/configserver:latest' }
    [pscustomobject]@{ Module = 'eurekaServer'; Image = 'yassinandkingo/eurekaserver:latest' }
    [pscustomobject]@{ Module = 'gateway'; Image = 'yassinandkingo/gateway:latest' }
    [pscustomobject]@{ Module = 'projectService'; Image = 'yassinandkingo/projectservice:latest' }
    [pscustomobject]@{ Module = 'deploymentService'; Image = 'yassinandkingo/deploymentservice:latest' }
)

function Assert-DockerRunning {
    & docker info --format '{{.ServerVersion}}' *> $null
    if ($LASTEXITCODE -ne 0) {
        throw 'Docker Desktop is not running or the Docker CLI is unavailable. Start Docker Desktop and retry.'
    }
}

function Invoke-Compose {
    param(
        [Parameter(Mandatory = $true)]
        [string[]] $ComposeArguments
    )

    $previousErrorAction = $ErrorActionPreference
    $ErrorActionPreference = 'Continue'
    try {
        & docker compose -f $script:ComposeFile -f $script:LocalComposeFile @ComposeArguments 2>&1 | ForEach-Object { Write-Host $_ }
        $composeExitCode = $LASTEXITCODE
    }
    finally {
        $ErrorActionPreference = $previousErrorAction
    }

    if ($composeExitCode -ne 0) {
        throw ("docker compose {0} failed with exit code {1}." -f ($ComposeArguments -join ' '), $composeExitCode)
    }
}

function Invoke-ImageBuild {
    Assert-DockerRunning

    Write-Host '[build] Building application images from Dockerfiles...' -ForegroundColor Cyan
    Invoke-Compose @('build')

    foreach ($entry in $script:ModuleImages) {
        & docker image inspect $entry.Image *> $null
        if ($LASTEXITCODE -ne 0) {
            throw "Image '$($entry.Image)' was not found in the local Docker daemon after the build. Check the '$($entry.Module)' build section and Dockerfile."
        }

        Write-Host ("[ok]    {0}" -f $entry.Image) -ForegroundColor Green
    }
}

function Show-Help {
    Write-Host @'
CloudOps local development wrapper

Usage:
  .\scripts\cloudops.ps1 build
  .\scripts\cloudops.ps1 up -d
  .\scripts\cloudops.ps1 up -d --scale projectservice=2
  .\scripts\cloudops.ps1 stop
  .\scripts\cloudops.ps1 start
  .\scripts\cloudops.ps1 restart
  .\scripts\cloudops.ps1 down
  .\scripts\cloudops.ps1 ps
  .\scripts\cloudops.ps1 logs -f
  .\scripts\cloudops.ps1 config -q

Notes:
  - 'up' builds all five application images from their Dockerfiles before starting Compose.
  - 'build' only builds and verifies the images.
  - 'start' and 'restart' use 'docker compose up -d' so Config Server and
    Eureka health/dependency ordering is honored. They never rebuild.
  - '--build', '-v' and '--volumes' are rejected to protect the lifecycle
    behavior and the PostgreSQL volume.
'@
}

$allArgs = @($args)
$command = if ($allArgs.Count -gt 0) { [string] $allArgs[0] } else { 'help' }
$composeArgs = @()
if ($allArgs.Count -gt 1) {
    $composeArgs = @($allArgs[1..($allArgs.Count - 1)])
}

switch ($command.ToLowerInvariant()) {
    'up' {
        if ($composeArgs -contains '--build') {
            throw "Do not pass '--build': 'up' already builds images from Dockerfiles. Use '.\scripts\cloudops.ps1 build' or 'up' without --build."
        }
        Assert-DockerRunning
        Invoke-ImageBuild
        Invoke-Compose (@('up') + $composeArgs)
    }
    'build' {
        Invoke-ImageBuild
    }
    'stop' {
        Assert-DockerRunning
        Invoke-Compose (@('stop') + $composeArgs)
    }
    'start' {
        if ($composeArgs -contains '--build') {
            throw "Do not pass '--build': lifecycle commands do not rebuild. Use '.\scripts\cloudops.ps1 build' first."
        }
        Assert-DockerRunning
        Invoke-Compose (@('up', '-d') + $composeArgs)
    }
    'restart' {
        if ($composeArgs -contains '--build') {
            throw "Do not pass '--build': lifecycle commands do not rebuild. Use '.\scripts\cloudops.ps1 build' first."
        }
        Assert-DockerRunning
        Invoke-Compose @('stop')
        Invoke-Compose (@('up', '-d') + $composeArgs)
    }
    'down' {
        if (($composeArgs -contains '-v') -or ($composeArgs -contains '--volumes')) {
            throw "Refusing to remove volumes. Run 'down' without '-v'/'--volumes' to keep PostgreSQL data."
        }
        Assert-DockerRunning
        Invoke-Compose (@('down') + $composeArgs)
    }
    'ps' {
        Assert-DockerRunning
        Invoke-Compose (@('ps') + $composeArgs)
    }
    'logs' {
        Assert-DockerRunning
        Invoke-Compose (@('logs') + $composeArgs)
    }
    'config' {
        Invoke-Compose (@('config') + $composeArgs)
    }
    'help' {
        Show-Help
    }
    default {
        Show-Help
        throw "Unknown command '$command'."
    }
}
