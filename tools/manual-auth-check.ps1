# Manual auth checks for P4-1 (PowerShell 5.1 compatible, ASCII only).
#
# Talks HTTP only - no database password needed. The app must already be
# running. Start it in another window first:
#     .\tools\run-dev.ps1 -Port 8080
# Then:
#     .\tools\manual-auth-check.ps1 -Port 8080
#
# Uses .NET WebRequestSession cookies, so no curl (curl's TLS backend is broken
# on this machine) and no bash are required.

[CmdletBinding()]
param(
    [int]$Port = 8080
)

$ErrorActionPreference = 'Stop'
$Base = "http://127.0.0.1:$Port"
$results = New-Object System.Collections.ArrayList

function Record([string]$name, [bool]$ok, [string]$detail) {
    [void]$results.Add([pscustomobject]@{ Name = $name; Ok = $ok; Detail = $detail })
    $tag = if ($ok) { 'PASS' } else { 'FAIL' }
    Write-Host ("[{0}] {1} - {2}" -f $tag, $name, $detail)
}

function Test-Port {
    $client = New-Object System.Net.Sockets.TcpClient
    try {
        $iar = $client.BeginConnect('127.0.0.1', $Port, $null, $null)
        if (-not $iar.AsyncWaitHandle.WaitOne(700)) { return $false }
        $client.EndConnect($iar)
        return $true
    } catch { return $false }
    finally { $client.Close() }
}

function Test-Up {
    if (-not (Test-Port)) { return $false }
    try {
        $r = Invoke-WebRequest -Uri "$Base/health" -UseBasicParsing -TimeoutSec 3
        return ([int]$r.StatusCode -eq 200)
    } catch { return $false }
}

function Http($session, [string]$method, [string]$path, $body, [string]$token) {
    $p = @{
        Uri = "$Base$path"; Method = $method; WebSession = $session
        UseBasicParsing = $true; TimeoutSec = 15
    }
    if ($null -ne $body) {
        $p.Body = ($body | ConvertTo-Json -Compress)
        $p.ContentType = 'application/json'
    }
    if ($token) { $p.Headers = @{ 'X-CSRF-TOKEN' = $token } }
    try {
        $r = Invoke-WebRequest @p
        return [pscustomobject]@{ Code = [int]$r.StatusCode; Body = $r.Content }
    } catch {
        $resp = $_.Exception.Response
        if (-not $resp) { throw }
        $text = ''
        $stream = $resp.GetResponseStream()
        if ($stream) {
            $reader = New-Object System.IO.StreamReader($stream)
            $text = $reader.ReadToEnd()
            $reader.Dispose()
        }
        return [pscustomobject]@{ Code = [int]$resp.StatusCode; Body = $text }
    }
}

function New-WebSession2 { New-Object Microsoft.PowerShell.Commands.WebRequestSession }

function SessionId($s) {
    $cookie = $s.Cookies.GetCookies($Base)['JSESSIONID']
    if ($cookie) { return $cookie.Value } else { return '' }
}

function Short([string]$v) {
    if ($v.Length -le 8) { return $v } else { return $v.Substring(0, 8) }
}

if (-not (Test-Up)) {
    throw "App not reachable at $Base. Start it first in another window: .\tools\run-dev.ps1 -Port $Port"
}
Write-Host "App is up at $Base."

$user = 'ps_' + (Get-Random -Minimum 100000 -Maximum 999999)
$pass = 'Aa1' + (Get-Random -Minimum 100000 -Maximum 999999)
$newPass = 'Bb2' + (Get-Random -Minimum 100000 -Maximum 999999)

# 1) unauthenticated API -> 401 JSON
$anon = New-WebSession2
$r = Http $anon 'GET' '/api/files' $null $null
Record '1. GET /api/files without session -> 401' ($r.Code -eq 401) "status=$($r.Code)"

# 2) state change without CSRF -> 403
$r = Http $anon 'POST' '/api/auth/login' @{ username = 'x'; password = 'y' } $null
Record '2. POST /api/auth/login without CSRF -> 403' ($r.Code -eq 403) "status=$($r.Code)"

# 3) CSRF endpoint issues token + session
$s1 = New-WebSession2
$csrf1 = Invoke-RestMethod -Uri "$Base/api/auth/csrf" -WebSession $s1
$idBefore = SessionId $s1
Record '3. GET /api/auth/csrf -> 200 with token and session' (($null -ne $csrf1.token) -and ($idBefore.Length -gt 0)) "sid=$(Short $idBefore)"

# 4) register -> 201
$r = Http $s1 'POST' '/api/auth/register' @{ username = $user; password = $pass } $csrf1.token
Record '4. POST /api/auth/register -> 201' ($r.Code -eq 201) "status=$($r.Code)"

# 5) login -> 200 and session id rotates
$r = Http $s1 'POST' '/api/auth/login' @{ username = $user; password = $pass } $csrf1.token
$idAfter = SessionId $s1
Record '5. POST /api/auth/login -> 200' ($r.Code -eq 200) "status=$($r.Code)"
Record '5b. session id rotated on login' (($idAfter.Length -gt 0) -and ($idAfter -ne $idBefore)) "before=$(Short $idBefore) after=$(Short $idAfter)"

# 6) lockout: 5 wrong attempts -> 401 each, 6th with correct password -> 429
$lockUser = 'lk_' + (Get-Random -Minimum 100000 -Maximum 999999)
$s2 = New-WebSession2
$csrf2 = Invoke-RestMethod -Uri "$Base/api/auth/csrf" -WebSession $s2
$null = Http $s2 'POST' '/api/auth/register' @{ username = $lockUser; password = $pass } $csrf2.token
$codes = @()
for ($i = 1; $i -le 5; $i++) {
    $r = Http $s2 'POST' '/api/auth/login' @{ username = $lockUser; password = ('wrong' + $i) } $csrf2.token
    $codes += $r.Code
}
$r = Http $s2 'POST' '/api/auth/login' @{ username = $lockUser; password = $pass } $csrf2.token
$allWrong = (($codes -join ',') -eq '401,401,401,401,401')
Record '6. 5 failures then correct password -> 429' ($allWrong -and ($r.Code -eq 429)) "fail=$($codes -join ',') sixth=$($r.Code)"

# 7) logout -> 204, replay -> 401
$r = Http $s1 'POST' '/api/auth/logout' $null $csrf1.token
Record '7. POST /api/auth/logout -> 204' ($r.Code -eq 204) "status=$($r.Code)"
$r = Http $s1 'GET' '/api/files' $null $null
Record '7b. replay after logout -> 401' ($r.Code -eq 401) "status=$($r.Code)"

# 8) password change invalidates every session
$u = 'pw_' + (Get-Random -Minimum 100000 -Maximum 999999)
$a = New-WebSession2; $ca = Invoke-RestMethod -Uri "$Base/api/auth/csrf" -WebSession $a
$b = New-WebSession2; $cb = Invoke-RestMethod -Uri "$Base/api/auth/csrf" -WebSession $b
$null = Http $a 'POST' '/api/auth/register' @{ username = $u; password = $pass } $ca.token
$null = Http $a 'POST' '/api/auth/login' @{ username = $u; password = $pass } $ca.token
$null = Http $b 'POST' '/api/auth/login' @{ username = $u; password = $pass } $cb.token
$r = Http $a 'PUT' '/api/auth/password' @{ oldPassword = $pass; newPassword = $newPass } $ca.token
$okChange = ($r.Code -eq 204)
$r2 = Http $b 'GET' '/api/auth/me' $null $null
Record '8. password change -> 204 and other session -> 401' ($okChange -and ($r2.Code -eq 401)) "change=$($r.Code) other=$($r2.Code)"

$c = New-WebSession2; $cc = Invoke-RestMethod -Uri "$Base/api/auth/csrf" -WebSession $c
$old = Http $c 'POST' '/api/auth/login' @{ username = $u; password = $pass } $cc.token
$new = Http $c 'POST' '/api/auth/login' @{ username = $u; password = $newPass } $cc.token
Record '8b. old password rejected, new accepted' (($old.Code -eq 401) -and ($new.Code -eq 200)) "old=$($old.Code) new=$($new.Code)"

$failed = @($results | Where-Object { -not $_.Ok })
Write-Host ''
Write-Host ("Summary: {0}/{1} passed" -f ($results.Count - $failed.Count), $results.Count)
if ($failed.Count -gt 0) {
    Write-Host 'FAILED checks:'
    $failed | ForEach-Object { Write-Host (" - {0}: {1}" -f $_.Name, $_.Detail) }
    exit 1
}
exit 0
