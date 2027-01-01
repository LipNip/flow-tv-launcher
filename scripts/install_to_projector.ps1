param(
    [Parameter(Mandatory = $true)]
    [string]$ProjectorIp,

    [int]$Port = 0,

    [ValidateSet("TestOnly", "SoftOverride", "FullReplace")]
    [string]$Mode = "TestOnly",

    [string]$ApkPath = "",

    [string]$HaUrl = "http://homeassistant.local:8123",

    [string]$HaToken = "",

    [string]$TempEntity = "",
    [string]$HumidityEntity = "",
    [string]$LuxEntity = "",
    [string]$PressureEntity = ""
)

$ErrorActionPreference = "Stop"

# Locate ADB (PATH first, then default Android SDK path on Windows)
$adbCmd = Get-Command adb -ErrorAction SilentlyContinue
$adb = if ($adbCmd) { $adbCmd.Source } else { "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe" }
if (-not (Test-Path $adb)) {
    throw "ADB not found. Install Android Platform-Tools or add adb to PATH."
}

# Resolve APK (explicit path -> release APK -> debug APK -> local folder)
$apk = $ApkPath
if (-not $apk) {
    $candidates = @(
        (Join-Path $PSScriptRoot "..\app\build\outputs\apk\release\app-release.apk"),
        (Join-Path $PSScriptRoot "..\app\build\outputs\apk\debug\app-debug.apk"),
        (Join-Path $PSScriptRoot "FlowTvLauncher-v1.1.4.apk"),
        (Join-Path $PSScriptRoot "FlowTvLauncher-v1.1.3.apk"),
        (Join-Path $PSScriptRoot "FlowTvLauncher-v1.1.2.apk"),
        (Join-Path $PSScriptRoot "FlowTvLauncher-v1.1.1.apk"),
        (Join-Path $PSScriptRoot "FlowTvLauncher-v1.1.0.apk"),
        (Join-Path $PSScriptRoot "FlowTvLauncher-v1.0.0.apk")
    )
    $apk = $candidates | Where-Object { Test-Path $_ } | Select-Object -First 1
}
if (-not $apk -or -not (Test-Path $apk)) {
    throw "APK not found. Download it from GitHub Releases or pass -ApkPath <path-to-apk>."
}

# Connect over Wi-Fi (some Android TV projectors such as Wanbo T6 Max listen on port 3333)
$portsToTry = if ($Port -gt 0) { @($Port) } else { @(5555, 3333) }
$target = $null
foreach ($p in $portsToTry) {
    Write-Host "Connecting to ${ProjectorIp}:$p ..." -ForegroundColor Cyan
    $out = & $adb connect "${ProjectorIp}:$p" 2>&1 | Out-String
    Write-Host $out.Trim()
    if ($out -match "connected to|already connected") {
        $target = "${ProjectorIp}:$p"
        break
    }
}
if (-not $target) {
    throw "Could not connect to $ProjectorIp. Enable Developer Options -> Network/ADB Debugging on the TV device."
}

$model = (& $adb -s $target shell getprop ro.product.model).Trim()
$androidVer = (& $adb -s $target shell getprop ro.build.version.release).Trim()
$abi = (& $adb -s $target shell getprop ro.product.cpu.abi).Trim()
Write-Host "Device: $model | Android $androidVer | ABI: $abi" -ForegroundColor Green

# Detect and save stock HOME launchers for instant rollback
$homeDump = (& $adb -s $target shell cmd package query-activities --brief -a android.intent.action.MAIN -c android.intent.category.HOME) | Out-String
$stockPkgs = @()
foreach ($line in ($homeDump -split "`r?`n")) {
    if ($line -match "^\s*([a-zA-Z0-9._]+)/") {
        $candidate = $matches[1]
        if ($candidate -ne "com.flowtv.launcher" -and $candidate -ne "com.android.tv.settings" -and $candidate -ne "android" -and ($stockPkgs -notcontains $candidate)) {
            $stockPkgs += $candidate
        }
    }
}
$backupFile = Join-Path $PSScriptRoot "stock_launcher_backup.txt"
if ($stockPkgs.Count -gt 0) {
    [System.IO.File]::WriteAllText($backupFile, ($stockPkgs -join "`n"), (New-Object System.Text.UTF8Encoding($false)))
    Write-Host "Backed up stock HOME package(s): $($stockPkgs -join ', ')" -ForegroundColor Yellow
}

Write-Host "Installing $(Split-Path $apk -Leaf) ..." -ForegroundColor Cyan
& $adb -s $target install -r -g $apk

# Optional: provision Home Assistant config directly via private app storage
if ($HaToken) {
    $cfg = @{
        baseUrl = $HaUrl.TrimEnd('/')
        token = $HaToken
    }
    if ($TempEntity) { $cfg["tempEntity"] = $TempEntity }
    if ($HumidityEntity) { $cfg["humidityEntity"] = $HumidityEntity }
    if ($LuxEntity) { $cfg["luxEntity"] = $LuxEntity }
    if ($PressureEntity) { $cfg["pressureEntity"] = $PressureEntity }
    $jsonStr = $cfg | ConvertTo-Json -Compress

    $tmp = [System.IO.Path]::GetTempFileName()
    $remoteTmp = "/data/local/tmp/ha_config_$PID.json"
    [System.IO.File]::WriteAllText($tmp, $jsonStr, (New-Object System.Text.UTF8Encoding($false)))
    try {
        & $adb -s $target push $tmp $remoteTmp | Out-Null
        $res = & $adb -s $target shell "cat $remoteTmp | run-as com.flowtv.launcher sh -c 'mkdir -p files && cat > files/ha_config.json'; rm -f $remoteTmp" 2>&1 | Out-String
        if ($LASTEXITCODE -eq 0 -and $res -notmatch "not debuggable") {
            Write-Host "Home Assistant config provisioned to private app storage." -ForegroundColor Green
        } else {
            Write-Host "Note: release APK is non-debuggable (run-as disabled). Enter URL & token inside the Climate panel on the TV." -ForegroundColor Yellow
        }
    } finally {
        Remove-Item $tmp -Force -ErrorAction SilentlyContinue
    }
}

& $adb -s $target shell am start -n "com.flowtv.launcher/.ui.MainActivity" | Out-Null

if ($Mode -eq "SoftOverride" -or $Mode -eq "FullReplace") {
    $svc = "com.flowtv.launcher/com.flowtv.launcher.service.HomeInterceptService"
    $existing = (& $adb -s $target shell "settings get secure enabled_accessibility_services").Trim()
    $newVal = if ($existing -and $existing -ne "null" -and $existing -notmatch "HomeInterceptService") { "$existing`:$svc" } else { $svc }
    & $adb -s $target shell "settings put secure enabled_accessibility_services '$newVal'"
    & $adb -s $target shell "settings put secure accessibility_enabled 1"
}

if ($Mode -eq "FullReplace") {
    if ($stockPkgs.Count -eq 0) {
        throw "FullReplace aborted: no stock launcher detected to back up safely."
    }
    Write-Host "Setting Flow TV as default HOME and disabling (NOT deleting) stock launcher(s)..." -ForegroundColor Yellow
    & $adb -s $target shell cmd package set-home-activity "com.flowtv.launcher/.ui.MainActivity"
    foreach ($pkg in $stockPkgs) {
        & $adb -s $target shell pm disable-user --user 0 $pkg
    }
    Write-Host "Done! Roll back anytime with: .\scripts\rollback_launcher.ps1 -ProjectorIp $ProjectorIp" -ForegroundColor Green
} elseif ($Mode -eq "SoftOverride") {
    Write-Host "Done! SoftOverride enabled (Home key intercepted via AccessibilityService)." -ForegroundColor Green
} else {
    Write-Host "Done! Installed in safe TestOnly mode (stock launcher untouched)." -ForegroundColor Green
}
