# Wrapper: validates a 【复核包】/【复核回执】 via the single Python implementation.
# Rules: docs/00-kickoff.md 3.3-3.8. Usage:
#   .\tools\check-handoff.ps1 -Path .\handoff.txt

[CmdletBinding()]
param(
    [Parameter(Mandatory = $true)][string]$Path
)

$py = Get-Command python -ErrorAction SilentlyContinue
if (-not $py) {
    Write-Host "FAIL: python not found. Install Python 3 and rerun."
    exit 2
}
& $py.Source (Join-Path $PSScriptRoot 'check_handoff.py') $Path
exit $LASTEXITCODE
