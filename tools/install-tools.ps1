# One-time setup: install JDK 21 (Temurin) and Maven 3.9.16 into .tools/
# Usage (normal PowerShell, admin NOT required):
#   powershell -NoProfile -ExecutionPolicy Bypass -File "D:\Akira-ChansCSstudyfolder\java\tools\install-tools.ps1"
# Note: keep this file ASCII-only. Windows PowerShell 5.1 reads .ps1 as ANSI (GBK)
#       when there is no BOM, so non-ASCII text breaks parsing.

$ErrorActionPreference = "Stop"
$ProgressPreference    = "SilentlyContinue"

$root  = Split-Path -Parent $PSScriptRoot
$tools = Join-Path $root ".tools"
New-Item -ItemType Directory -Force -Path $tools | Out-Null

function Get-File($url, $out) {
    if (Test-Path $out) { Write-Host "[skip] $out"; return }
    Write-Host "[get ] $url"
    Invoke-WebRequest -Uri $url -OutFile $out -UseBasicParsing
}

# --- 1. Temurin JDK 21 LTS ---
$jdkZip  = Join-Path $tools "temurin21.zip"
$jdkHome = Join-Path $tools "jdk-21"
if (-not (Test-Path (Join-Path $jdkHome "bin\java.exe"))) {
    Get-File "https://api.adoptium.net/v3/binary/latest/21/ga/windows/x64/jdk/hotspot/normal/eclipse" $jdkZip
    Expand-Archive -Path $jdkZip -DestinationPath $tools -Force
    $jdk = Get-ChildItem $tools -Directory -Filter "jdk-21*" | Where-Object { $_.Name -ne "jdk-21" } | Select-Object -First 1
    if ($jdk) { Rename-Item -LiteralPath $jdk.FullName -NewName "jdk-21" }
    if (Test-Path (Join-Path $jdkHome "bin\java.exe")) { Remove-Item $jdkZip -Force }
}

# --- 2. Maven 3.9.16 ---
$mvnHome = Join-Path $tools "apache-maven-3.9.16"
if (-not (Test-Path (Join-Path $mvnHome "bin\mvn.cmd"))) {
    $mvnZip = Join-Path $tools "maven-3.9.16.zip"
    Get-File "https://dlcdn.apache.org/maven/maven-3/3.9.16/binaries/apache-maven-3.9.16-bin.zip" $mvnZip
    Expand-Archive -Path $mvnZip -DestinationPath $tools -Force
    if (Test-Path (Join-Path $mvnHome "bin\mvn.cmd")) { Remove-Item $mvnZip -Force }
}

# --- 3. user-level env vars (for your own terminal / VS Code) ---
setx JAVA_HOME  "$jdkHome" | Out-Null
setx MAVEN_HOME "$mvnHome" | Out-Null
setx MAVEN_OPTS "-Dmaven.repo.local=$root\.m2repo -Xmx1g -Dfile.encoding=UTF-8" | Out-Null

# --- 4. self check ---
# java -version writes to stderr. With $ErrorActionPreference=Stop and 2>&1,
# PowerShell 5.1 turns native stderr into a TERMINATING NativeCommandError.
# So: relax the preference and do NOT redirect.
$ErrorActionPreference = "Continue"
$env:JAVA_HOME = $jdkHome
Write-Host ""
Write-Host "=== java -version ==="
& "$jdkHome\bin\java.exe" -version
Write-Host ""
Write-Host "=== mvn -v ==="
& "$mvnHome\bin\mvn.cmd" -v

Write-Host ""
Write-Host "Done. Open a NEW terminal (or restart VS Code) to pick up the env vars."
Write-Host "Next: start MySQL (admin PowerShell): Start-Service MySQL96"
