<#
.SYNOPSIS
    高德车机版「飞屏」布局切换 —— 等价于车机上的三指滑动：
      小屏 (Mode 1)：地图 472x404 贴在仪表盘一角
      全屏 (Mode 2)：地图铺满 1920x720

.DESCRIPTION
    原理：向高德的标准车机协议广播 AUTONAVI_STANDARD_BROADCAST_RECV，
    keyType=10116 会走 cl.doAction() -> sf0.l(operateType, mode) ->
    kf0.g(...) 重设 surface 尺寸，即仪表盘布局切换。

      KEY_TYPE                 = 10116
      EXTSCREEN_OPERATE_TYPE   = 0      (0=应用/显示)
      EXTSCREEN_WINDOW_INFO    = 1001   (即 MultipleScreen.json 里的 WindowId)
      EXTSCREEN_MODE_INFO      = 1 小屏 / 2 全屏

.PARAMETER Mode
    Full   全屏（默认）
    Small  小屏
    Toggle 切换（模拟一次三指滑动）

.EXAMPLE
    .\amap-cast-mode.ps1            # 全屏
    .\amap-cast-mode.ps1 -Mode Toggle
#>
[CmdletBinding()]
param(
    [ValidateSet('Full', 'Small', 'Toggle')]
    [string]$Mode = 'Full',
    [string]$Device = '',
    [string]$AdbPath = '',
    [string]$Package = 'com.autonavi.amapauto',
    [int]$WindowId = 1001,
    [string]$StateFile = ''
)

$ErrorActionPreference = 'Stop'

function Write-Step($msg) { Write-Host "[*] $msg" -ForegroundColor Cyan }
function Write-Ok($msg)   { Write-Host "[+] $msg" -ForegroundColor Green }
function Write-Warn2($msg){ Write-Host "[!] $msg" -ForegroundColor Yellow }

function Resolve-Adb {
    if ($AdbPath -and (Test-Path $AdbPath)) { return (Resolve-Path $AdbPath).Path }
    # 优先用随包携带的 adb：整个文件夹拷到别的电脑也能直接跑
    $bundled = Join-Path $PSScriptRoot 'scrcpy\adb.exe'
    if (Test-Path $bundled) { return $bundled }
    $cmd = Get-Command adb -ErrorAction SilentlyContinue
    if ($cmd) { return $cmd.Source }
    foreach ($p in @('C:\Android\Sdk\platform-tools\adb.exe','C:\leidian\LDPlayer9\adb.exe','C:\leidian\LDPlayer14\adb.exe')) {
        if (Test-Path $p) { return $p }
    }
    throw '找不到 adb.exe，请用 -AdbPath 指定'
}

$Adb = Resolve-Adb
$devices = (& $Adb devices 2>&1) | Where-Object { $_ -match '^\S+\s+device$' } | ForEach-Object { ($_ -split '\s+')[0] }
if (-not $devices) { throw '没有在线的 adb 设备，请先启动模拟器' }
if ($Device) {
    if ($devices -notcontains $Device) { throw "设备 $Device 不在线" }
    $serial = $Device
} else {
    $serial = ($devices | Where-Object { $_ -like 'emulator-*' } | Select-Object -First 1)
    if (-not $serial) { $serial = $devices[0] }
}

$FULL = 2
$SMALL = 1
if (-not $StateFile) { $StateFile = Join-Path $PSScriptRoot '_cast_mode.txt' }

function Get-CurrentMode {
    if (Test-Path $StateFile) {
        $t = (Get-Content $StateFile -Raw).Trim()
        $n = 0
        if ([int]::TryParse($t, [ref]$n) -and ($n -eq $FULL -or $n -eq $SMALL)) { return $n }
    }
    return $SMALL
}

switch ($Mode) {
    'Full'   { $target = $FULL }
    'Small'  { $target = $SMALL }
    'Toggle' { if ((Get-CurrentMode) -eq $FULL) { $target = $SMALL } else { $target = $FULL } }
}

$name = if ($target -eq $FULL) { '全屏' } else { '小屏' }
Write-Step "切换仪表盘布局 -> $name (mode=$target)"

$broadcast = "am broadcast -a AUTONAVI_STANDARD_BROADCAST_RECV -n $Package/com.autonavi.amapauto.adapter.internal.AmapAutoBroadcastReceiver --ei KEY_TYPE 10116 --ei EXTSCREEN_OPERATE_TYPE 0 --ei EXTSCREEN_WINDOW_INFO $WindowId --ei EXTSCREEN_MODE_INFO $target"
$out = & $Adb -s $serial shell $broadcast 2>&1
if (($out -join ' ') -match 'Broadcast completed') {
    Set-Content -Path $StateFile -Value $target -Encoding ASCII
    Start-Sleep -Milliseconds 1200
    Write-Ok "已切到$name。等待 1 秒左右画面生效。"
} else {
    Write-Warn2 '广播发送失败：'
    $out | ForEach-Object { Write-Host "    $_" -ForegroundColor DarkGray }
    Write-Warn2 '请先运行 一键飞屏.bat 建立投屏连接。'
}
