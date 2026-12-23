# Signs the unsigned prod release APK with the Violence release key, then checks the
# result carries the same certificate as the published v0.9.5 release.
# apksigner asks for the password itself: it is never typed into a file or a command line.
#
#   .\scripts\sign-release.ps1                    (arm64-v8a, nearly every modern phone)
#   .\scripts\sign-release.ps1 -Abi universal
param(
    [ValidateSet("arm64-v8a", "armeabi-v7a", "x86_64", "universal")]
    [string]$Abi = "arm64-v8a",
    [string]$Keystore = "$env:USERPROFILE\violence-keys\violence-release.jks",
    [string]$Alias = "violence"
)
$ErrorActionPreference = "Stop"

$published = "ed72cf4d6d45e21819365bd43f8959d59934b849cc1f8d795434d619dd48f7de"
$sdk = if ($env:ANDROID_HOME) { $env:ANDROID_HOME } else { "$env:LOCALAPPDATA\Android\Sdk" }
$apksigner = Join-Path $sdk "build-tools\35.0.0\apksigner.bat"
$dir = Join-Path (Split-Path $PSScriptRoot -Parent) "app\build\outputs\apk\prod\release"

$unsigned = Get-ChildItem $dir -Filter "*-android-$Abi.apk" |
    Sort-Object LastWriteTime -Descending | Select-Object -First 1
if (-not $unsigned) { throw "No $Abi release APK in $dir. Build :app:assembleProdRelease first." }
if (-not (Test-Path $Keystore)) { throw "No keystore at $Keystore" }
$signed = Join-Path $dir ($unsigned.BaseName + "-signed.apk")

& $apksigner sign --ks $Keystore --ks-key-alias $Alias --out $signed $unsigned.FullName
if ($LASTEXITCODE -ne 0) { throw "Signing failed (wrong password or alias?)" }

$certs = & $apksigner verify --print-certs $signed
if ($LASTEXITCODE -ne 0) { throw "The signed APK does not verify" }
if (($certs -join "`n") -match $published) {
    Write-Host "Signed with the published release key." -ForegroundColor Green
} else {
    Write-Warning "This key is NOT the one on the published release: it will not install over it."
    $certs | Select-String "SHA-256"
}
Write-Host "APK: $signed"
