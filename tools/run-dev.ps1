# Start the app locally in the foreground (Ctrl+C to stop). ASCII only.



#



# Usage (from the project root):



#   .\tools\run-dev.ps1                 # build if needed, then run on 8080



#   .\tools\run-dev.ps1 -Port 18080     # another port when 8080 is taken



#   .\tools\run-dev.ps1 -SkipBuild      # do not run maven first



#



# It asks for the sfs_app database password once and only exports it to the



# child process. Nothing is written to disk.







[CmdletBinding()]



param(



    [int]$Port = 8080,



    [switch]$SkipBuild



)







$ErrorActionPreference = 'Stop'



$root = Split-Path -Parent $PSScriptRoot



$mvn = Join-Path $root 'tools\mvn.cmd'



$jar = Join-Path $root 'target\secure-file-system-0.1.0-SNAPSHOT.jar'

# Clean machine / zip: use the bundled JDK when present, otherwise PATH java.
$java = Join-Path $root '.tools\jdk-21\bin\java.exe'
if (-not (Test-Path $java)) { $java = 'java' }

# SFS_MASTER_KEY is mandatory (10-spec 4.4 / 8.2); never print or store it.
# Read it from the current process, then from the user-level environment (setx).
if (-not $env:SFS_MASTER_KEY) {
    $env:SFS_MASTER_KEY = [Environment]::GetEnvironmentVariable('SFS_MASTER_KEY', 'User')
}
if (-not $env:SFS_MASTER_KEY) {
    Write-Host 'SFS_MASTER_KEY is missing: setx SFS_MASTER_KEY "<Base64 32 bytes>" and open a new terminal.' -ForegroundColor Red
    exit 1
}







if (-not $SkipBuild) {



    Write-Host "Building ..."



    & $mvn -q -DskipTests package



    if ($LASTEXITCODE -ne 0) { throw "Build failed (exit $LASTEXITCODE)." }



}







if (-not (Test-Path $jar)) { throw "Jar not found: $jar" }







if (-not $env:SPRING_DATASOURCE_PASSWORD) {



    $sec = Read-Host -AsSecureString 'sfs_app database password'



    $bstr = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($sec)



    try { $env:SPRING_DATASOURCE_PASSWORD = [Runtime.InteropServices.Marshal]::PtrToStringBSTR($bstr) }



    finally { [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($bstr) }



}



if (-not $env:SPRING_DATASOURCE_URL) {



    $env:SPRING_DATASOURCE_URL = 'jdbc:mysql://127.0.0.1:3306/secure_file_db?useUnicode=true&characterEncoding=UTF-8&serverTimezone=Asia/Shanghai&useSSL=false&allowPublicKeyRetrieval=true'



}



if (-not $env:SPRING_DATASOURCE_USERNAME) { $env:SPRING_DATASOURCE_USERNAME = 'sfs_app' }







$tmp = Join-Path $root ".tmp"



New-Item -ItemType Directory -Force -Path $tmp | Out-Null



Write-Host "Starting app on port $Port (Ctrl+C to stop) ..."



& $java "-Djava.io.tmpdir=$tmp" "-Dfile.encoding=UTF-8" -jar $jar "--server.port=$Port"



