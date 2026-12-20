param(
    [Parameter(Mandatory = $true)]
    [string]$ProjectorIp,

    [int]$Port = 0,

    [string[]]$StockPackages = @()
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

if (-not $StockPackages -or $StockPackages.Count -eq 0) {
    $backupFile = Join-Path $PSScriptRoot "stock_launcher_backup.txt"
    if (Test-Path $backupFile) {
        $StockPackages = Get-Content $backupFile | ForEach-Object { $_.Trim() } | Where-Object { $_ }
    }
}
if (-not $StockPackages -or $StockPackages.Count -eq 0) {
    throw "Вкажи -StockPackages <назва.пакета> (файл stock_launcher_backup.txt не знайдено)."
}

foreach ($pkg in $StockPackages) {
    Write-Host "Відновлюємо пакет: $pkg ..." -ForegroundColor Yellow
    & $adb -s $target shell pm enable --user 0 $pkg
}
& $adb -s $target shell am start -a android.intent.action.MAIN -c android.intent.category.HOME
Write-Host "Готово! Стандартне меню проєктора повернуто." -ForegroundColor Green
