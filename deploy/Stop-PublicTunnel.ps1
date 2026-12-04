#requires -Version 7.0
[CmdletBinding()]
param()
$ErrorActionPreference = 'Stop'
$projectRoot = Split-Path -Parent $PSScriptRoot
$stateFile = Join-Path $projectRoot 'build/deployment/ssh-tunnel.json'
$knownHosts = Join-Path $projectRoot 'build/deployment/localhost-run-known-hosts'
if (Test-Path -LiteralPath $stateFile) {
    $saved = Get-Content -Raw -LiteralPath $stateFile | ConvertFrom-Json
    $candidate = Get-Process -Id $saved.ProcessId -ErrorAction SilentlyContinue
    $details = Get-CimInstance Win32_Process -Filter "ProcessId=$($saved.ProcessId)" -ErrorAction SilentlyContinue
    if ($candidate -and $candidate.ProcessName -eq 'ssh' -and
            $candidate.StartTime.ToUniversalTime() -eq ([DateTimeOffset]$saved.StartedAt).UtcDateTime -and
            $details.CommandLine -like '*nokey@localhost.run*' -and $details.CommandLine -like '*80:127.0.0.1:18080*' -and
            $details.CommandLine.Contains($knownHosts)) {
        Stop-Process -Id $candidate.Id
    }
    Remove-Item -LiteralPath $stateFile
}
$urlFile = Join-Path $projectRoot 'build/deployment/current-url.txt'
if (Test-Path -LiteralPath $urlFile) { Remove-Item -LiteralPath $urlFile }
