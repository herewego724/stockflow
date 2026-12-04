#requires -Version 7.0
[CmdletBinding()]
param()
$ErrorActionPreference = 'Stop'
$projectRoot = Split-Path -Parent $PSScriptRoot
$envFile = Join-Path $PSScriptRoot '.env.demo'
if (-not (Test-Path -LiteralPath $envFile)) { throw 'No demo configuration exists yet.' }
& (Join-Path $PSScriptRoot 'Stop-PublicTunnel.ps1')
& docker compose --project-name stockflow-demo --env-file $envFile -f (Join-Path $projectRoot 'compose.prod.yaml') -f (Join-Path $projectRoot 'compose.demo.yaml') --profile public down
if ($LASTEXITCODE -ne 0) { throw 'Could not stop the demo containers.' }
Write-Output 'Demo stopped. Public access is closed. Saved demo data is retained.'
