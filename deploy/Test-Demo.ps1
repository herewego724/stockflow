#requires -Version 7.0
[CmdletBinding()]
param([string]$BaseUrl)

$ErrorActionPreference = 'Stop'
$projectRoot = Split-Path -Parent $PSScriptRoot
if (-not $BaseUrl) { $BaseUrl = (Get-Content -Raw (Join-Path $projectRoot 'build/deployment/current-url.txt')).Trim() }
$uri = [uri]$BaseUrl
if ($uri.Scheme -ne 'https' -or $uri.AbsolutePath -ne '/' -or $uri.UserInfo) { throw 'Use the HTTPS root address of your demo.' }
$BaseUrl = $BaseUrl.TrimEnd('/')
$admin = Get-Content -Raw (Join-Path $PSScriptRoot '.demo-admin.json') | ConvertFrom-Json
$checks = [System.Collections.Generic.List[string]]::new()

function Assert-Demo {
    param([bool]$Condition, [string]$Name)
    if (-not $Condition) { throw "Failed: $Name" }
    $checks.Add($Name)
}
function Get-CsrfHeaders {
    param($Session)
    $token = Invoke-RestMethod "$BaseUrl/api/auth/csrf" -WebSession $Session -TimeoutSec 15
    $headers = @{}; $headers[$token.headerName] = $token.token
    return $headers
}
function Send-Json {
    param([string]$Path, [string]$Method, $Body, $Session, $Headers)
    Invoke-WebRequest "$BaseUrl$Path" -Method $Method -WebSession $Session -Headers $Headers -ContentType 'application/json; charset=utf-8' -Body ($Body | ConvertTo-Json) -TimeoutSec 20 -SkipHttpErrorCheck
}

$health = Invoke-RestMethod "$BaseUrl/api/ready" -TimeoutSec 20
Assert-Demo ($health.status -eq 'UP') 'HTTPS readiness'
$anonymous = Invoke-WebRequest "$BaseUrl/api/dashboard" -SkipHttpErrorCheck -TimeoutSec 15
Assert-Demo ($anonymous.StatusCode -eq 401) 'Anonymous dashboard rejected'

$token = Invoke-RestMethod "$BaseUrl/api/auth/csrf" -SessionVariable adminSession -TimeoutSec 15
$headers = @{}; $headers[$token.headerName] = $token.token
$login = Invoke-WebRequest "$BaseUrl/api/auth/login" -Method Post -WebSession $adminSession -Headers $headers -Body @{email=$admin.email;password=$admin.password} -TimeoutSec 15
Assert-Demo ($login.StatusCode -eq 204) 'Administrator login'
$cookie = $login.Headers['Set-Cookie'] -join ';'
Assert-Demo ($cookie -match '(?i);\s*Secure' -and $cookie -match '(?i);\s*HttpOnly' -and $cookie -match '(?i)SameSite=Lax') 'Secure HttpOnly SameSite session cookie'
$headers = Get-CsrfHeaders $adminSession
$baseline = Invoke-RestMethod "$BaseUrl/api/dashboard" -WebSession $adminSession -TimeoutSec 15
$fixtureIds = @()
foreach ($product in @(@{name='무선 키보드';price=69000;stockQuantity=10},@{name='무선 마우스';price=29000;stockQuantity=0},@{name='USB 허브';price=39000;stockQuantity=5})) {
    $response = Send-Json '/api/products' 'Post' $product $adminSession $headers
    Assert-Demo ($response.StatusCode -eq 201) 'Product creation'
    $fixtureIds += ($response.Content | ConvertFrom-Json).id
}
$productId = $fixtureIds[0]
$increase = Send-Json "/api/products/$productId/stock/increase" 'Post' @{quantity=5} $adminSession $headers
Assert-Demo ($increase.StatusCode -eq 200 -and ($increase.Content | ConvertFrom-Json).stockQuantity -eq 15) 'Stock increase'
$decrease = Send-Json "/api/products/$productId/stock/decrease" 'Post' @{quantity=3} $adminSession $headers
Assert-Demo ($decrease.StatusCode -eq 200 -and ($decrease.Content | ConvertFrom-Json).stockQuantity -eq 12) 'Stock decrease'
$rejected = Send-Json "/api/products/$productId/stock/decrease" 'Post' @{quantity=13} $adminSession $headers
Assert-Demo ($rejected.StatusCode -eq 409) 'Insufficient stock rejected'
$csrfFreeSession = [Microsoft.PowerShell.Commands.WebRequestSession]::new()
$csrfFreeSession.Cookies = $adminSession.Cookies
$withoutCsrf = Send-Json "/api/products/$productId/stock/increase" 'Post' @{quantity=1} $csrfFreeSession @{}
Assert-Demo ($withoutCsrf.StatusCode -eq 403) 'Missing CSRF rejected'
$update = Send-Json "/api/products/$productId" 'Put' @{name='무선 키보드 Pro';price=79000} $adminSession $headers
Assert-Demo ($update.StatusCode -eq 200) 'Product update'

$indexed = $false
for ($attempt=0; $attempt -lt 30; $attempt++) {
    $search = Invoke-WebRequest "$BaseUrl/api/products/search?query=Pro&page=0&size=10" -WebSession $adminSession -SkipHttpErrorCheck -TimeoutSec 15
    if ($search.StatusCode -eq 200) {
        $hit = ($search.Content | ConvertFrom-Json).content | Where-Object id -eq $productId | Select-Object -First 1
        if ($hit -and $hit.name -eq '무선 키보드 Pro' -and $hit.price -eq 79000 -and $hit.stockQuantity -eq 12) { $indexed=$true; break }
    }
    Start-Sleep -Seconds 1
}
Assert-Demo $indexed 'Automatic Elasticsearch indexing with latest DB fields'
$history = Invoke-RestMethod "$BaseUrl/api/products/$productId/stock/movements?page=0&size=10" -WebSession $adminSession -TimeoutSec 15
Assert-Demo ($history.totalElements -eq 3 -and $history.content[0].afterQuantity -eq 12) 'Immutable history and rejected-write rollback'
$dashboard = Invoke-RestMethod "$BaseUrl/api/dashboard" -WebSession $adminSession -TimeoutSec 15
Assert-Demo ($dashboard.metrics.totalProducts -eq $baseline.metrics.totalProducts+3 -and $dashboard.metrics.outOfStockProducts -eq $baseline.metrics.outOfStockProducts+1 -and $dashboard.metrics.totalStockQuantity -eq $baseline.metrics.totalStockQuantity+17) 'Dashboard matches stock operations'

$memberEmail = 'demo-review-' + [guid]::NewGuid().ToString('N').Substring(0,12) + '@example.com'
$memberPassword = 'StockFlow-demo-review-2026!'
Invoke-RestMethod "$BaseUrl/api/auth/csrf" -SessionVariable memberSession -TimeoutSec 15 | Out-Null
$memberHeaders = Get-CsrfHeaders $memberSession
$signup = Send-Json '/api/auth/signup' 'Post' @{email=$memberEmail;password=$memberPassword;name='발표 검증 회원'} $memberSession $memberHeaders
Assert-Demo ($signup.StatusCode -eq 201) 'Member signup'
$memberHeaders = Get-CsrfHeaders $memberSession
$memberLogin = Invoke-WebRequest "$BaseUrl/api/auth/login" -Method Post -WebSession $memberSession -Headers $memberHeaders -Body @{email=$memberEmail;password=$memberPassword} -TimeoutSec 15
Assert-Demo ($memberLogin.StatusCode -eq 204) 'Member login'
$memberHeaders = Get-CsrfHeaders $memberSession
$forbidden = Send-Json '/api/products' 'Post' @{name='권한 검증';price=1000;stockQuantity=1} $memberSession $memberHeaders
Assert-Demo ($forbidden.StatusCode -eq 403) 'Member cannot create products'
$memberDashboard = Invoke-RestMethod "$BaseUrl/api/dashboard" -WebSession $memberSession -TimeoutSec 15
Assert-Demo ($memberDashboard.metrics.totalStockQuantity -eq $dashboard.metrics.totalStockQuantity) 'Member can read dashboard'
$logout = Invoke-WebRequest "$BaseUrl/api/auth/logout" -Method Post -WebSession $memberSession -Headers $memberHeaders -TimeoutSec 15
$me = Invoke-WebRequest "$BaseUrl/api/auth/me" -WebSession $memberSession -SkipHttpErrorCheck -TimeoutSec 15
Assert-Demo ($logout.StatusCode -eq 204 -and $me.StatusCode -eq 401) 'Logout invalidates session'

$result = [pscustomobject]@{VerifiedAt=[DateTimeOffset]::UtcNow;BaseUrl=$BaseUrl;Passed=$checks.Count;Checks=$checks;FixtureIds=$fixtureIds;Metrics=$dashboard.metrics}
$resultPath = Join-Path $projectRoot 'build/deployment/public-smoke-result.json'
$result | ConvertTo-Json -Depth 5 | Set-Content -LiteralPath $resultPath -Encoding utf8
$result | ConvertTo-Json -Depth 5
