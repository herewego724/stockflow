#requires -Version 7.0
[CmdletBinding()]
param()
$ErrorActionPreference = 'Stop'
$projectRoot = Split-Path -Parent $PSScriptRoot
$envFile = Join-Path $PSScriptRoot '.env.demo'
if (-not (Test-Path -LiteralPath $envFile)) { throw 'Start the demo first.' }
$composeArgs = @('compose', '--project-name', 'stockflow-demo', '--env-file', $envFile,
    '-f', (Join-Path $projectRoot 'compose.prod.yaml'), '-f', (Join-Path $projectRoot 'compose.demo.yaml'))
$backupDirectory = Join-Path $projectRoot 'build/demo-backups'
[System.IO.Directory]::CreateDirectory($backupDirectory) | Out-Null
$backupName = 'stockflow-' + (Get-Date -Format 'yyyyMMdd-HHmmss-fff') + '.dump'
$backupPath = Join-Path $backupDirectory $backupName
$containerPath = '/tmp/' + $backupName
& docker @composeArgs exec -T postgres pg_dump -U stockflow -d stockflow -Fc -f $containerPath
if ($LASTEXITCODE -ne 0) { throw 'Database backup failed.' }
& docker @composeArgs cp "postgres:$containerPath" $backupPath
if ($LASTEXITCODE -ne 0) { throw 'Could not copy the database backup.' }
if ((Get-Item -LiteralPath $backupPath).Length -eq 0) { throw 'The database backup is empty.' }
Write-Output $backupPath
