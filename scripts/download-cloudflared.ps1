<#
.SYNOPSIS
    Downloads official Cloudflare cloudflared Linux ARM binaries (arm64-v8a and armeabi-v7a)
    and installs them as libcloudflared.so inside app/src/main/jniLibs/ for Android packaging.
#>
param(
    [string]$Version = "latest"
)

$ErrorActionPreference = "Stop"
$ProgressPreference = "SilentlyContinue"
$ProjectRoot = Split-Path -Parent $PSScriptRoot

$Targets = @(
    @{ Abi = "arm64-v8a"; Asset = "cloudflared-linux-arm64" },
    @{ Abi = "armeabi-v7a"; Asset = "cloudflared-linux-armhf" }
)

foreach ($t in $Targets) {
    $TargetDir = Join-Path $ProjectRoot "app\src\main\jniLibs\$($t.Abi)"
    $TargetFile = Join-Path $TargetDir "libcloudflared.so"

    if ($Version -eq "latest") {
        $DownloadUrl = "https://github.com/cloudflare/cloudflared/releases/latest/download/$($t.Asset)"
    } else {
        $DownloadUrl = "https://github.com/cloudflare/cloudflared/releases/download/$Version/$($t.Asset)"
    }

    New-Item -ItemType Directory -Force -Path $TargetDir | Out-Null

    Write-Host "Downloading $($t.Asset) ($Version) for $($t.Abi)..." -ForegroundColor Cyan
    Invoke-WebRequest -Uri $DownloadUrl -OutFile $TargetFile -UseBasicParsing

    $FileInfo = Get-Item $TargetFile
    if ($FileInfo.Length -lt 10000000) {
        throw "Downloaded file for $($t.Abi) looks too small ($($FileInfo.Length) bytes)."
    }

    # Verify ELF magic bytes (0x7F 'E' 'L' 'F')
    $Header = [System.IO.File]::ReadAllBytes($TargetFile)[0..3]
    if ($Header[0] -ne 0x7F -or $Header[1] -ne 0x45 -or $Header[2] -ne 0x4C -or $Header[3] -ne 0x46) {
        throw "Downloaded file for $($t.Abi) is not a valid ELF binary."
    }

    $Hash = (Get-FileHash -Path $TargetFile -Algorithm SHA256).Hash
    Write-Host "Installed $($t.Abi)/libcloudflared.so ($([math]::Round($FileInfo.Length / 1MB, 2)) MB) SHA256=$Hash" -ForegroundColor Green
}
