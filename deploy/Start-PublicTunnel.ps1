#requires -Version 7.0
[CmdletBinding()]
param()
$ErrorActionPreference = 'Stop'
$projectRoot = Split-Path -Parent $PSScriptRoot
$resultDirectory = Join-Path $projectRoot 'build/deployment'
[System.IO.Directory]::CreateDirectory($resultDirectory) | Out-Null
$stateFile = Join-Path $resultDirectory 'ssh-tunnel.json'
$outputFile = Join-Path $resultDirectory 'ssh-tunnel.log'
$errorFile = Join-Path $resultDirectory 'ssh-tunnel-error.log'
$knownHosts = Join-Path $resultDirectory 'localhost-run-known-hosts'
$ssh = (Get-Command ssh -ErrorAction Stop).Source
$keyscan = (Get-Command ssh-keyscan -ErrorAction Stop).Source
$keygen = (Get-Command ssh-keygen -ErrorAction Stop).Source
$process = $null

if (Test-Path -LiteralPath $stateFile) {
    $saved = Get-Content -Raw -LiteralPath $stateFile | ConvertFrom-Json
    $candidate = Get-Process -Id $saved.ProcessId -ErrorAction SilentlyContinue
    $details = Get-CimInstance Win32_Process -Filter "ProcessId=$($saved.ProcessId)" -ErrorAction SilentlyContinue
    if ($candidate -and $candidate.ProcessName -eq 'ssh' -and
            $candidate.StartTime.ToUniversalTime() -eq ([DateTimeOffset]$saved.StartedAt).UtcDateTime -and
            $details.CommandLine -like '*nokey@localhost.run*' -and $details.CommandLine -like '*80:127.0.0.1:18080*' -and
            $details.CommandLine.Contains($knownHosts)) {
        $process = $candidate
    }
}

if (-not $process) {
    $keys = & $keyscan -T 10 -t ed25519 localhost.run 2>$null
    if (-not $keys) { throw 'Could not read the public tunnel server key.' }
    $keys | Set-Content -LiteralPath $knownHosts -Encoding ascii
    $fingerprint = (& $keygen -lf $knownHosts -E sha256 | Out-String)
    # Published by https://localhost.run/docs/security ; do not accept an unknown key.
    if ($fingerprint -notmatch 'SHA256:pG6qrBxubYfWa1Zadu/V0NUgjEDiBds/7e2xzte/QNM(?:\s|$)') {
        throw 'The tunnel server key does not match its documented fingerprint.'
    }
    $sshArguments = @('-T', '-o', 'BatchMode=yes', '-o', 'IdentitiesOnly=yes', '-o', 'IdentityFile=none',
        '-o', 'StrictHostKeyChecking=yes', '-o', "UserKnownHostsFile=`"$knownHosts`"", '-o', 'HostKeyAlgorithms=ssh-ed25519',
        '-o', 'ServerAliveInterval=30', '-o', 'ServerAliveCountMax=3', '-o', 'ExitOnForwardFailure=yes',
        '-R', '80:127.0.0.1:18080', 'nokey@localhost.run', '--', '--output', 'json', '--inject-http-proxy-headers')
    $process = Start-Process -FilePath $ssh -ArgumentList $sshArguments -WindowStyle Hidden -PassThru -RedirectStandardOutput $outputFile -RedirectStandardError $errorFile
    @{ProcessId=$process.Id;StartedAt=$process.StartTime.ToUniversalTime().ToString('O')} |
        ConvertTo-Json | Set-Content -LiteralPath $stateFile -Encoding utf8
}

for ($attempt=0; $attempt -lt 45; $attempt++) {
    if (Test-Path -LiteralPath $outputFile) {
        $registered = @(Get-Content -LiteralPath $outputFile | Where-Object { $_.StartsWith('{') } | ForEach-Object {
            try { $_ | ConvertFrom-Json } catch { }
        } | Where-Object { $_.type -eq 'run.localhost.tunnel.registered' })
        if ($registered.Count -gt 0) {
            $address = $registered[-1].data.address
            if ($address -notmatch '^[a-zA-Z0-9.-]+\.lhr\.life$') { throw 'Unexpected public tunnel address.' }
            $url = 'https://' + $address
            $url | Set-Content -LiteralPath (Join-Path $resultDirectory 'current-url.txt') -Encoding utf8
            return $url
        }
    }
    $process.Refresh()
    if ($process.HasExited) { throw "The SSH tunnel stopped. Check $errorFile" }
    Start-Sleep -Seconds 1
}
throw 'The tunnel address was not issued in time. Run Stop-Demo.ps1 before retrying.'
