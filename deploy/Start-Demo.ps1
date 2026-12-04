#requires -Version 7.0
[CmdletBinding()]
param(
    [switch]$Build,
    [switch]$Share,
    [ValidateSet('LocalhostRun', 'Cloudflare')]
    [string]$TunnelProvider = 'LocalhostRun'
)

$ErrorActionPreference = 'Stop'
$projectRoot = Split-Path -Parent $PSScriptRoot
$envFile = Join-Path $PSScriptRoot '.env.demo'
$credentialFile = Join-Path $PSScriptRoot '.demo-admin.json'
$utf8 = New-Object System.Text.UTF8Encoding($false)
$composeArgs = @('compose', '--project-name', 'stockflow-demo', '--env-file', $envFile,
    '-f', (Join-Path $projectRoot 'compose.prod.yaml'), '-f', (Join-Path $projectRoot 'compose.demo.yaml'))

function Invoke-DemoCompose {
    param([string[]]$Arguments)
    & docker @composeArgs @Arguments
    if ($LASTEXITCODE -ne 0) { throw 'Demo container operation failed. Check the output above.' }
}

function New-DemoSecret {
    $bytes = New-Object byte[] 24
    $generator = [System.Security.Cryptography.RandomNumberGenerator]::Create()
    try { $generator.GetBytes($bytes) } finally { $generator.Dispose() }
    return ([System.BitConverter]::ToString($bytes)).Replace('-', '').ToLowerInvariant()
}

Push-Location $projectRoot
try {
    & docker info --format '{{.ServerVersion}}' | Out-Null
    if ($LASTEXITCODE -ne 0) { throw 'Start Docker Desktop, then try again.' }
    if (-not (Test-Path -LiteralPath $envFile)) {
        $adminPassword = New-DemoSecret
        $settings = @(
            'STOCKFLOW_IMAGE=stockflow:demo',
            'STOCKFLOW_DOMAIN=localhost',
            'STOCKFLOW_ACME_EMAIL=demo@example.com',
            "STOCKFLOW_DB_PASSWORD=$(New-DemoSecret)",
            "STOCKFLOW_ELASTIC_PASSWORD=$(New-DemoSecret)",
            'STOCKFLOW_BOOTSTRAP_ADMIN_ENABLED=true',
            'STOCKFLOW_BOOTSTRAP_ADMIN_EMAIL=demo-admin@example.com',
            "STOCKFLOW_BOOTSTRAP_ADMIN_PASSWORD=$adminPassword",
            'STOCKFLOW_BOOTSTRAP_ADMIN_NAME=발표 관리자'
        )
        [System.IO.File]::WriteAllLines($envFile, $settings, $utf8)
        $credentials = @{ email = 'demo-admin@example.com'; password = $adminPassword }
        [System.IO.File]::WriteAllText($credentialFile, ($credentials | ConvertTo-Json), $utf8)
    }

    $jar = Join-Path $projectRoot 'build/libs/stockflow-0.0.1-SNAPSHOT.jar'
    if ($Build -or -not (Test-Path -LiteralPath $jar)) {
        & (Join-Path $projectRoot 'gradlew.bat') bootJar --no-daemon
        if ($LASTEXITCODE -ne 0) { throw 'Application build failed.' }
    }
    Invoke-DemoCompose -Arguments @('config', '--quiet')
    Invoke-DemoCompose -Arguments @('up', '-d', '--build', '--wait', '--wait-timeout', '240', 'app', 'proxy')

    $settingsText = [System.IO.File]::ReadAllText($envFile)
    if ($settingsText -match '(?m)^STOCKFLOW_BOOTSTRAP_ADMIN_ENABLED=true\r?$') {
        $settingsText = $settingsText -replace '(?m)^STOCKFLOW_BOOTSTRAP_ADMIN_ENABLED=true\r?$', 'STOCKFLOW_BOOTSTRAP_ADMIN_ENABLED=false'
        $settingsText = $settingsText -replace '(?m)^STOCKFLOW_BOOTSTRAP_ADMIN_PASSWORD=.*$', 'STOCKFLOW_BOOTSTRAP_ADMIN_PASSWORD='
        [System.IO.File]::WriteAllText($envFile, $settingsText, $utf8)
        Invoke-DemoCompose -Arguments @('up', '-d', '--no-deps', '--wait', '--wait-timeout', '120', 'app')
    }

    Invoke-DemoCompose -Arguments @('restart', 'proxy')
    $ready = $null
    for ($attempt=0; $attempt -lt 10; $attempt++) {
        try {
            $ready = Invoke-RestMethod 'http://127.0.0.1:18080/api/ready' -TimeoutSec 5
            if ($ready.status -eq 'UP') { break }
        } catch { }
        Start-Sleep -Seconds 1
    }
    if ($ready.status -ne 'UP') { throw 'Demo readiness check failed.' }

    $publicUrl = $null
    if ($Share) {
        if ($TunnelProvider -eq 'LocalhostRun') {
            $publicUrl = & (Join-Path $PSScriptRoot 'Start-PublicTunnel.ps1')
        } else {
            Invoke-DemoCompose -Arguments @('--profile', 'public', 'up', '-d', '--no-deps', 'tunnel')
            $tunnelId = (& docker @composeArgs ps --all --quiet tunnel | Out-String).Trim()
            $startedAt = (& docker inspect --format '{{.State.StartedAt}}' $tunnelId | Out-String).Trim()
            for ($attempt = 0; $attempt -lt 45; $attempt++) {
                $tunnelLog = (& docker @composeArgs logs --no-color --since $startedAt tunnel 2>&1 | Out-String)
                if ($tunnelLog -match 'https://[a-z0-9-]+\.trycloudflare\.com') {
                    $publicUrl = $Matches[0]
                    break
                }
                $tunnelState = (& docker inspect --format '{{.State.Status}}' $tunnelId | Out-String).Trim()
                if ($tunnelState -eq 'exited') {
                    throw 'The public tunnel stopped before an address was issued. Check the tunnel logs; a 429 response means the provider temporarily refused the request. Try again later.'
                }
                Start-Sleep -Seconds 1
            }
            if (-not $publicUrl) { throw 'Temporary public URL was not created. Check the tunnel logs.' }
            $resultDirectory = Join-Path $projectRoot 'build/deployment'
            [System.IO.Directory]::CreateDirectory($resultDirectory) | Out-Null
            [System.IO.File]::WriteAllText((Join-Path $resultDirectory 'current-url.txt'), $publicUrl, $utf8)
        }
    }

    [pscustomobject]@{
        LocalHealth = 'http://127.0.0.1:18080/api/ready'
        PublicUrl = $publicUrl
        AdminCredentials = $credentialFile
        StopCommand = '.\deploy\Stop-Demo.ps1'
    }
} finally {
    Pop-Location
}
