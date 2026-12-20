param(
    [Parameter(Mandatory = $true)]
    [string]$ProjectorIp,

    [int]$Port = 0
)

$ErrorActionPreference = "Stop"
$adb = "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe"
$portsToTry = if ($Port -gt 0) { @($Port) } else { @(5555, 3333) }
$target = $null
foreach ($p in $portsToTry) {
    $out = & $adb connect "${ProjectorIp}:$p" 2>&1 | Out-String
    if ($out -match "connected to|already connected") {
        $target = "${ProjectorIp}:$p"
        break
    }
}
if (-not $target) {
    throw "Не вдалося підключитись до $ProjectorIp"
}

$abi = (& $adb -s $target shell getprop ro.product.cpu.abi).Trim()
Write-Host "Архітектура проєктора: $abi" -ForegroundColor Cyan

# Fetch latest official release metadata from reisxd/TizenTubeCobalt
$release = Invoke-RestMethod -Uri "https://api.github.com/repos/reisxd/TizenTubeCobalt/releases/latest" -Headers @{ "User-Agent" = "FlowTvLauncherSetup" }
$prefer = if ($abi -match "arm64") { "arm64" } else { "arm" }
$asset = $release.assets | Where-Object {
    $_.name -match "\.apk$" -and (
        ($prefer -eq "arm64" -and $_.name -match "arm64") -or
        ($prefer -eq "arm" -and $_.name -notmatch "arm64" -and $_.name -match "arm")
    )
} | Select-Object -First 1

if (-not $asset) {
    $asset = $release.assets | Where-Object { $_.name -match "\.apk$" } | Select-Object -First 1
}
if (-not $asset) {
    throw "Не знайдено APK у релізі TizenTubeCobalt $($release.tag_name)"
}

$dest = Join-Path $env:TEMP $asset.name
Write-Host "Завантаження $($asset.name) ($($release.tag_name))..." -ForegroundColor Cyan
Invoke-WebRequest -Uri $asset.browser_download_url -OutFile $dest -UseBasicParsing
try {
    & $adb -s $target install -r $dest
    Write-Host "TizenTube Cobalt ($($release.tag_name)) успішно встановлено! Лаунчер автоматично підхопить його на плитці YouTube." -ForegroundColor Green
} finally {
    Remove-Item $dest -Force -ErrorAction SilentlyContinue
}
