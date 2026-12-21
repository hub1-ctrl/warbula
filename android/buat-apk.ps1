# Membuat APK WARBULA dari isi terbaru folder WARBULA-Buku-Navigasi.
# Jalankan:  powershell -ExecutionPolicy Bypass -File .\android\buat-apk.ps1
# Hasil: android\WARBULA-v<versi>.apk. Naikkan versionCode dan versionName di app\build.gradle tiap rilis.
$ErrorActionPreference = 'Stop'
$env:JAVA_HOME = 'C:\Program Files\Eclipse Adoptium\jdk-21.0.13.9-hotspot'
$env:ANDROID_HOME = Join-Path $env:LOCALAPPDATA 'Android\Sdk'
$sdk = ($env:ANDROID_HOME -replace '\\', '/') -replace ':', '\:'
Set-Content -Encoding ascii -Path (Join-Path $PSScriptRoot 'local.properties') -Value "sdk.dir=$sdk"

& (Join-Path $PSScriptRoot 'gradlew.bat') -p $PSScriptRoot assembleRelease lintRelease --console=plain
if ($LASTEXITCODE -ne 0) { throw 'Build APK gagal' }

$keluaran = Join-Path $PSScriptRoot 'app\build\outputs\apk\release'
$versi = (Get-Content (Join-Path $keluaran 'output-metadata.json') -Raw | ConvertFrom-Json).elements[0].versionName
$tujuan = Join-Path $PSScriptRoot "WARBULA-v$versi.apk"
Copy-Item (Join-Path $keluaran 'app-release.apk') $tujuan -Force
Write-Host "Selesai: $tujuan" -ForegroundColor Green
