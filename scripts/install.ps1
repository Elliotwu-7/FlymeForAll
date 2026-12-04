<#
.SYNOPSIS
  FlymeForAll — One-Click ADB Installer for Rooted Android Tablets (Windows PowerShell)
.EXAMPLE
  .\scripts\install.ps1
  .\scripts\install.ps1 -Serial 192.168.1.50:5555
  .\scripts\install.ps1 -LocalDir .\dist
  .\scripts\install.ps1 -RefreshWidgets
#>
param(
  [string]$Serial = "",
  [string]$LocalDir = "",
  [string]$Version = "v1.0.0",
  [switch]$RefreshWidgets,
  [switch]$NoReboot
)

$ErrorActionPreference = "Stop"
$Repo = "Elliotwu-7/FlymeForAll"
$ZipName = "FlymeForAll-Magisk-$Version.zip"
$CompatApkName = "FlymeLinkCompat-v7.apk"

if (-not (Get-Command adb -ErrorAction SilentlyContinue)) {
  Write-Error "adb not found. Please install Android Platform Tools and add adb to PATH."
}

if ([string]::IsNullOrEmpty($Serial)) {
  $lines = (& adb devices) | Select-Object -Skip 1 | Where-Object { $_ -match "\tdevice$" }
  if ($lines.Count -eq 0) { Write-Error "No ADB device detected. Connect your tablet and enable USB debugging." }
  if ($lines.Count -gt 1) { Write-Error "Multiple ADB devices found. Re-run with -Serial <id>." }
  $Serial = ($lines[0] -split "\t")[0].Trim()
}

function Invoke-Adb { param([string[]]$ArgsList) & adb -s $Serial @ArgsList }

Write-Host "[INFO] Target device: $Serial" -ForegroundColor Cyan
$model = (Invoke-Adb @("shell", "getprop", "ro.product.model")).Trim()
$api = [int](Invoke-Adb @("shell", "getprop", "ro.build.version.sdk")).Trim()
Write-Host "[INFO] Device: $model (Android API $api)" -ForegroundColor Cyan
if ($api -lt 30) { Write-Error "Android 11 (API 30)+ is required." }

$idOut = (Invoke-Adb @("shell", "su -c 'id'")) -join "`n"
if ($idOut -notmatch "uid=0") { Write-Error "Root (su) access denied. Grant Shell root in Magisk / KernelSU / APatch." }
Write-Host "[ OK ] Root access verified." -ForegroundColor Green

if ($RefreshWidgets) {
  Write-Host "[INFO] Refreshing Co Pad AppWidget metadata cache..." -ForegroundColor Cyan
  Invoke-Adb @("shell", "su -c 'for p in CoPadDeckBarWidgetProvider CoPadNaviWidgetProvider CoPadMusicWidgetProvider CoPadHvacWidgetProvider CoPadSeatWidgetProvider; do pm disable com.flyme.linkcompat.keeper/.`$p >/dev/null 2>&1; pm enable com.flyme.linkcompat.keeper/.`$p >/dev/null 2>&1; done'")
  Write-Host "[ OK ] Widget metadata refreshed!" -ForegroundColor Green
  exit 0
}

$RootDir = Split-Path -Parent $PSScriptRoot
$StageDir = if ($LocalDir) { $LocalDir } else { Join-Path $RootDir "dist" }
New-Item -ItemType Directory -Force -Path $StageDir | Out-Null

$ZipPath = Join-Path $StageDir $ZipName
$CompatPath = Join-Path $StageDir $CompatApkName

if (-not (Test-Path $ZipPath) -or -not (Test-Path $CompatPath)) {
  Write-Host "[INFO] Downloading $Version release assets from GitHub ($Repo)..." -ForegroundColor Cyan
  if (Get-Command gh -ErrorAction SilentlyContinue) {
    & gh release download $Version -R $Repo -D $StageDir -p $ZipName -p $CompatApkName --clobber
  } else {
    Invoke-WebRequest -Uri "https://github.com/$Repo/releases/download/$Version/$ZipName" -OutFile $ZipPath
    Invoke-WebRequest -Uri "https://github.com/$Repo/releases/download/$Version/$CompatApkName" -OutFile $CompatPath
  }
}

Write-Host "[INFO] Pushing & installing Magisk/KSU/APatch module..." -ForegroundColor Cyan
Invoke-Adb @("push", $ZipPath, "/data/local/tmp/flymeforall_module.zip")
$mgr = (Invoke-Adb @("shell", "su -c 'if command -v magisk >/dev/null 2>&1; then echo magisk; elif command -v ksud >/dev/null 2>&1; then echo ksu; elif command -v apd >/dev/null 2>&1; then echo apatch; else echo unknown; fi'")).Trim()
Write-Host "[INFO] Detected root manager: $mgr" -ForegroundColor Cyan

switch ($mgr) {
  "magisk" { Invoke-Adb @("shell", "su -c 'magisk --install-module /data/local/tmp/flymeforall_module.zip'") }
  "ksu"    { Invoke-Adb @("shell", "su -c 'ksud module install /data/local/tmp/flymeforall_module.zip'") }
  "apatch" { Invoke-Adb @("shell", "su -c 'apd module install /data/local/tmp/flymeforall_module.zip'") }
  default  {
    Invoke-Adb @("shell", "su -c 'cp /data/local/tmp/flymeforall_module.zip /sdcard/Download/$ZipName'")
    Write-Warning "Please flash /sdcard/Download/$ZipName manually in your root manager."
  }
}
Invoke-Adb @("shell", "rm -f /data/local/tmp/flymeforall_module.zip")
Write-Host "[ OK ] Systemless module installed." -ForegroundColor Green

Write-Host "[INFO] Installing $CompatApkName (non-incremental)..." -ForegroundColor Cyan
Invoke-Adb @("push", $CompatPath, "/data/local/tmp/FlymeLinkCompat.apk")
Invoke-Adb @("shell", "su -c 'pm install -r -g /data/local/tmp/FlymeLinkCompat.apk'")
Invoke-Adb @("shell", "rm -f /data/local/tmp/FlymeLinkCompat.apk")
Write-Host "[ OK ] FlymeLinkCompat installed cleanly." -ForegroundColor Green

Write-Host @"

======================================================================
  NEXT STEPS ON YOUR TABLET:
======================================================================
  1. Open LSPosed Manager -> Modules -> "FlymeLinkCompat"
  2. Toggle "Enable module" ON (all 13 recommended scopes auto-select)
  3. Reboot your tablet!
  4. Open "领克车控" to pair with your car and add Co Pad desktop widgets.
======================================================================
"@ -ForegroundColor Yellow

if (-not $NoReboot) {
  $ans = Read-Host "Reboot tablet now? [y/N]"
  if ($ans -match "^[Yy]$") {
    Invoke-Adb @("shell", "su -c 'setprop sys.powerctl reboot'")
    Write-Host "[ OK ] Reboot triggered." -ForegroundColor Green
  }
}
