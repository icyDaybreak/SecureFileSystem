# Validate a 【复核包】 or 【复核回执】 block (ASCII code, UTF-8 BOM, PowerShell 5.1 safe).
#
# Usage:
#   .\tools\check-handoff.ps1 -Path .\handoff.txt
#
# Exit code 0 = PASS, 1 = FAIL. Rules live in docs/00-kickoff.md 3.3 / 3.4 / 3.7.

[CmdletBinding()]
param(
    [Parameter(Mandatory = $true)][string]$Path
)

$ErrorActionPreference = 'Stop'
$errors = New-Object System.Collections.ArrayList

if (-not (Test-Path $Path)) { Write-Host "FAIL: file not found: $Path"; exit 1 }
$text = Get-Content -Raw -Path $Path -Encoding UTF8
$lines = $text -split "`r?`n"

$first = ''
foreach ($l in $lines) { if ($l.Trim().Length -gt 0) { $first = $l.Trim(); break } }

$type = ''
if ($first -match '^【复核包】') { $type = 'packet' }
elseif ($first -match '^【复核回执】') { $type = 'receipt' }
else { [void]$errors.Add('首行必须是【复核包】或【复核回执】') }

if ($type -eq 'packet') {
    $required = @('卡号：', 'commit：', '审计表：', '命令：', '变更摘要：', '风险自述：', '遗留：')
}
elseif ($type -eq 'receipt') {
    $required = @('卡号：', '审计表：', '结论：', '签字：', '授权：', '落盘：', '证据：', '遗留：', '【增加可靠的测试点】', '下一步：')
}
else { $required = @() }

foreach ($key in $required) {
    if (-not $text.Contains($key)) { [void]$errors.Add("缺字段：$key") }
}

$cardLine = ($lines | Where-Object { $_.Trim() -match '^卡号：' } | Select-Object -First 1)
if (-not $cardLine) {
    [void]$errors.Add('卡号为空')
} else {
    $card = ($cardLine.Trim() -replace '^卡号：\s*', '').Trim()
    if ($card.Length -eq 0) { [void]$errors.Add('卡号为空') }
    elseif ($card -notmatch '^P\d+-\d+') { [void]$errors.Add("卡号格式应为 P<阶段>-<序号>，实际：$card") }
}

if ($type -eq 'receipt') {
    if ($text -notmatch '结论：\s*(通过|打回|证据不足)') { [void]$errors.Add('结论只能是 通过 / 打回 / 证据不足') }

    $signLine = ($lines | Where-Object { $_.Trim() -match '^签字：' } | Select-Object -First 1)
    $sign = ''
    if ($signLine) { $sign = ($signLine.Trim() -replace '^签字：\s*', '').Trim() }
    if ($sign.Length -eq 0) { [void]$errors.Add('签字为空') }
    elseif ($sign -match 'AI|模型|助手|系统') { [void]$errors.Add('签字人不得是 AI/模型/助手/系统') }

    $authLine = ($lines | Where-Object { $_.Trim() -match '^授权：' } | Select-Object -First 1)
    $auth = ''
    if ($authLine) { $auth = ($authLine.Trim() -replace '^授权：\s*', '').Trim() }
    if ($auth.Length -eq 0) { [void]$errors.Add('授权原话为空：必须逐字引用人工确认的话') }
    elseif ($auth -match 'AI|模型|助手|系统') { [void]$errors.Add('授权不得由 AI/模型 代述') }

    if ($text -notmatch '落盘：\s*[0-9a-f]{7,}') { [void]$errors.Add('落盘必须是 7 位以上 sha') }
    if ($text -notmatch '→') { [void]$errors.Add('证据段必须含“命令 → 关键输出”') }

    $auditLine = ($lines | Where-Object { $_.Trim() -match '^审计表：' } | Select-Object -First 1)
    $repo = Split-Path -Parent $PSScriptRoot
    if (-not $auditLine) {
        [void]$errors.Add('审计表路径为空')
    } else {
        $auditRel = ($auditLine.Trim() -replace '^审计表：\s*', '').Trim()
        $auditPath = Join-Path $repo $auditRel
        if (-not (Test-Path $auditPath)) {
            [void]$errors.Add("审计表不存在：$auditRel")
        } else {
            $auditText = Get-Content -Raw -Path $auditPath -Encoding UTF8
            if ($auditText -notmatch '☑\s*通过') { [void]$errors.Add('审计表未勾选“☑ 通过”（人工可能还没签）') }
            $aSign = ($auditText -split "`r?`n" | Where-Object { $_ -match '签字人：' } | Select-Object -First 1)
            $aSignValue = ''
            if ($aSign) { $aSignValue = ($aSign -replace '.*签字人：', '').Trim() }
            if ($aSignValue.Length -eq 0) { [void]$errors.Add('审计表签字人为空') }
            elseif ($aSignValue -match 'AI|模型|助手|系统') { [void]$errors.Add('审计表签字人不得是 AI/模型') }
        }
    }
}

function Get-SectionLines([string[]]$all, [string]$key) {
    $out = New-Object System.Collections.ArrayList
    $inside = $false
    foreach ($l in $all) {
        $t = $l.Trim()
        if ($t -eq $key) { $inside = $true; continue }
        if ($inside) {
            if ($t -match '^【') { break }
            if ($t -match '^[\p{IsCJKUnifiedIdeographs}A-Za-z]+：') { break }
            if ($t.Length -gt 0) { [void]$out.Add($t) }
        }
    }
    return $out
}

if ($text.Contains('变更摘要：')) {
    $n = (Get-SectionLines $lines '变更摘要：').Count
    if ($n -gt 10) { [void]$errors.Add("变更摘要 $n 行，上限 10") }
    if ($n -eq 0) { [void]$errors.Add('变更摘要为空') }
}
if ($text.Contains('【增加可靠的测试点】')) {
    $n = (Get-SectionLines $lines '【增加可靠的测试点】').Count
    if ($n -eq 0) { [void]$errors.Add('【增加可靠的测试点】为空；没有就写“无”') }
    if ($n -gt 8) { [void]$errors.Add("增加可靠的测试点 $n 条，上限 8") }
}
if ($text.Contains('遗留：')) {
    $n = (Get-SectionLines $lines '遗留：').Count
    if ($n -gt 5) { [void]$errors.Add("遗留 $n 条，上限 5") }
}

if ($errors.Count -eq 0) {
    Write-Host "PASS: $type validated ($Path)"
    exit 0
}

Write-Host "FAIL: $($errors.Count) problem(s)"
foreach ($e in $errors) { Write-Host " - $e" }
exit 1
