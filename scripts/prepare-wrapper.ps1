$ErrorActionPreference = 'Stop'
$Root = Split-Path -Parent $PSScriptRoot
$Dest = Join-Path $Root 'gradle\wrapper\gradle-wrapper.jar'
$Expected = '81a82aaea5abcc8ff68b3dfcb58b3c3c429378efd98e7433460610fecd7ae45f'
$Url = 'https://raw.githubusercontent.com/gradle/gradle/v8.13.0/gradle/wrapper/gradle-wrapper.jar'
if ((Test-Path $Dest) -and ((Get-FileHash $Dest -Algorithm SHA256).Hash.ToLowerInvariant() -eq $Expected)) {
    exit 0
}
$Temp = "$Dest.tmp"
try {
    Invoke-WebRequest -Uri $Url -OutFile $Temp -UseBasicParsing
    $Actual = (Get-FileHash $Temp -Algorithm SHA256).Hash.ToLowerInvariant()
    if ($Actual -ne $Expected) { throw "Gradle Wrapper SHA-256 mismatch: $Actual" }
    Move-Item -Path $Temp -Destination $Dest -Force
    Write-Output 'Official Gradle 8.13 wrapper JAR downloaded and SHA-256 verified.'
} finally {
    if (Test-Path $Temp) { Remove-Item -Force $Temp }
}
