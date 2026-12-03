<#
.SYNOPSIS
    高德车机版「飞屏」接收端（免改 APK）—— 在模拟器里造一块 1920x720 仪表盘副屏，
    让高德把地图投上去，用 scrcpy 直接把这块副屏显示到 PC 上。

.DESCRIPTION
    逆向结论（高德 9.5 车机版）：
      · 高德用 DisplayManager 找「外部显示」，且写死取 display id = 1
        （日志：createExtScreen SYSTEM_PRESENTATION, extDisplays.size=N）
      · 找到后在其上开 android.app.Presentation，把引擎独立渲染的 1920x720
        LargeScreenSurface（WindowId=1001）贴进去
      · 面板布局取自 APK 内 assets/res/HmiRes/MultipleScreen.json

    便携说明：
      本目录自带 .\scrcpy\（含 scrcpy.exe 和 adb.exe），所有路径都相对脚本目录解析，
      整个文件夹拷到别的电脑即可使用，无需装 scrcpy 或 platform-tools。

    关于重启：
      Android 在一次开机内，非默认 display 的 id 只增不减（mNextNonDefaultDisplayId++）。
      所以只要「不删除副屏」，id 永远是 1，根本不需要重启。
      只有在你用 -Off -RemoveDisplay 真正删掉副屏后再开，id 才会变成 2；
      那时才需要重启模拟器复位（-AutoReboot），否则高德不会投。

.PARAMETER Off
    关闭：停掉 scrcpy + 退出高德。默认保留副屏（id 不变，下次开启秒开）。
    加 -RemoveDisplay 才真正移除副屏（下次开启需要重启模拟器）。

.PARAMETER RemoveDisplay
    配合 -Off：真正移除副屏。

.PARAMETER AutoReboot
    万一副屏 id 不是 1，自动重启模拟器复位（约 40 秒）。默认不重启，只提示。

.EXAMPLE
    .\amap-cluster-cast.ps1              # 一键开启（不重启）
    .\amap-cluster-cast.ps1 -Off         # 关闭（保留副屏）
    .\amap-cluster-cast.ps1 -Off -RemoveDisplay   # 彻底移除副屏
#>
[CmdletBinding()]
param(
    [switch]$Off,
    [switch]$RemoveDisplay,
    [switch]$KeepDisplay,
    [switch]$AutoReboot,
    [switch]$NoScrcpy,
    [switch]$NoRestart,
    [ValidateSet('Full', 'Small', 'Keep')]
    [string]$Mode = 'Full',
    [switch]$NoOverlay,
    [string]$Device = '',
    [string]$AdbPath = '',
    [string]$ScrcpyPath = '',
    [int]$Width = 1920,
    [int]$Height = 720,
    [int]$Dpi = 280,
    [string]$Package = 'com.autonavi.amapauto',
    [string]$LaunchActivity = 'com.autonavi.amapauto/com.autonavi.auto.remote.fill.UsbFillActivity',
    [int]$TimeoutSec = 90
)

$ErrorActionPreference = 'Stop'

function Write-Step($msg) { Write-Host "[*] $msg" -ForegroundColor Cyan }
function Write-Ok($msg)   { Write-Host "[+] $msg" -ForegroundColor Green }
function Write-Warn2($msg){ Write-Host "[!] $msg" -ForegroundColor Yellow }

# ---------- adb ----------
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
$env:ADB = $Adb   # 让 scrcpy 也使用同一个 adb
function Adb {
    param([Parameter(ValueFromRemainingArguments = $true)]$AdbArgs)
    $all = @()
    if ($script:Serial) { $all += @('-s', $script:Serial) }
    $all += $AdbArgs
    & $Adb @all 2>&1 | ForEach-Object { "$_" }
}

# ---------- 设备 ----------
$devices = (& $Adb devices 2>&1) | Where-Object { $_ -match '^\S+\s+device$' } | ForEach-Object { ($_ -split '\s+')[0] }
if (-not $devices) { throw '没有在线的 adb 设备：请启动雷电模拟器，或用 USB 连接手机并开启 USB 调试（首次连接需在手机上点“允许”）' }
if ($Device) {
    if ($devices -notcontains $Device) { throw "设备 $Device 不在线，当前在线: $($devices -join ', ')" }
    $script:Serial = $Device
} else {
    $script:Serial = ($devices | Select-Object -First 1)
}
if ($devices.Count -gt 1 -and -not $Device) {
    Write-Warn2 ("检测到多个设备: " + ($devices -join ', ') + "，默认用第一个；要指定请加 -Device <序列号>")
}
Write-Step "adb = $Adb"
Write-Ok "device = $script:Serial"
if ($script:Serial -notlike 'emulator-*') {
    Write-Warn2 '当前是真机：飞屏依赖系统能否创建「叠加视图」副屏，部分国产 ROM 会屏蔽'
}

function Get-OverlayDisplayId {
    $dump = Adb shell "dumpsys display"
    $current = $null
    $currentId = $null
    foreach ($line in $dump) {
        if ($line -match '^\s*Display (\d+):\s*$') {
            $current = [int]$Matches[1]; $currentId = $null
        } elseif ($line -match 'mDisplayId=(\d+)') {
            if ($null -eq $currentId) { $currentId = [int]$Matches[1] }
        } elseif ($line -match '叠加视图|uniqueId "overlay:') {
            if ($null -ne $currentId) { return $currentId }
            if ($null -ne $current) { return $current }
        }
    }
    return $null
}

# ---------- 关闭 ----------
if ($Off) {
    Write-Step '关闭飞屏...'
    Get-Process scrcpy -ErrorAction SilentlyContinue | Stop-Process -Force -ErrorAction SilentlyContinue

    # 显式关掉 PC 上的仪表叠加层（否则它要等 scrcpy 消失 5 秒后才自动退出）
    $ovPidFile = Join-Path $PSScriptRoot '_overlay.pid'
    if (Test-Path $ovPidFile) {
        $ovPid = 0
        $raw = (Get-Content $ovPidFile -Raw)
        if ($raw -and [int]::TryParse($raw.Trim(), [ref]$ovPid)) {
            Stop-Process -Id $ovPid -Force -ErrorAction SilentlyContinue
        }
        Remove-Item $ovPidFile -Force -ErrorAction SilentlyContinue
        Write-Step '已关闭仪表叠加层'
    }

    Adb shell "am force-stop $Package" | Out-Null

    $doRemove = $RemoveDisplay.IsPresent
    if (-not $RemoveDisplay -and -not $KeepDisplay) {
        $interactive = $true
        try { if ([Console]::IsInputRedirected) { $interactive = $false } } catch { $interactive = $false }
        if ($interactive) {
            Write-Host ''
            Write-Host '是否同时关闭「叠加视图 #1」副屏？' -ForegroundColor Yellow
            Write-Host '  [否 / 默认] 副屏保留：下次一键飞屏秒开，但模拟器画面左上角会一直留着 960x360 的预览窗。' -ForegroundColor DarkGray
            Write-Host '  [是]        彻底清掉副屏：模拟器干净，但下次开启无法一键完成——' -ForegroundColor DarkGray
            Write-Host '              必须把模拟器整个重启一次（约 40 秒）让 display id 复位，否则高德不会投屏。' -ForegroundColor DarkGray
            Write-Host '              届时请运行： 一键飞屏.bat -AutoReboot' -ForegroundColor DarkGray
            $ans = Read-Host '关闭副屏吗？(y/N)'
            if ($ans -match '^\s*(y|yes|是|1)\s*$') { $doRemove = $true }
        } else {
            Write-Step '非交互式运行，默认保留副屏（要移除请加 -RemoveDisplay）'
        }
    }

    if ($doRemove) {
        Adb shell "settings put global overlay_display_devices null" | Out-Null
        Write-Ok '已退出高德、关闭 scrcpy 和叠加层，并移除副屏。'
        Write-Warn2 '下次开启：请运行 一键飞屏.bat -AutoReboot（会自动重启模拟器复位 display id，约 40 秒），'
        Write-Warn2 '或先手动重启模拟器，再运行 一键飞屏.bat。'
    } else {
        Write-Ok '已退出高德、关闭 scrcpy 和叠加层（副屏保留，所以 id 仍是 1，下次开启秒开）。'
    }
    return
}

# ---------- 1. 确保副屏存在 ----------
$spec = "$Width`x$Height/$Dpi"
$id = Get-OverlayDisplayId
if ($null -eq $id) {
    Write-Step "副屏不存在，创建叠加视图: $spec"
    Adb shell "settings put global overlay_display_devices '$spec'" | Out-Null
    Start-Sleep -Milliseconds 1200
    $id = Get-OverlayDisplayId
} else {
    Write-Step "副屏已存在: display $id（无需重启）"
}
Write-Step "叠加视图 display id = $id"

if ($null -eq $id) {
    Write-Warn2 '没有创建出「叠加视图」副屏，投屏无法进行。'
    if ($script:Serial -notlike 'emulator-*') {
        Write-Warn2 '真机常见原因：ROM 屏蔽了 overlay_display_devices（"模拟副屏"开发者选项）。'
        Write-Warn2 ('手动确认： adb -s ' + $script:Serial + ' shell dumpsys display ^| findstr overlay')
        Write-Warn2 '如果结果里没有 overlay:1，说明这台设备不支持；脚本无法绕过（除非 root 后自己做 VirtualDisplay）。'
    } else {
        Write-Warn2 '模拟器上少见，可尝试重启模拟器后重跑本脚本。'
    }
    return
}

# ---------- 2. id 必须是 1 ----------
if ($id -ne 1) {
    Write-Warn2 "高德只认 display id = 1，当前是 $id（因为副屏被删过一次，id 递增了）。"
    if ($AutoReboot) {
        Write-Step '按 -AutoReboot 重启模拟器复位...'
        Adb reboot | Out-Null
        Start-Sleep -Seconds 5
        & $Adb -s $script:Serial wait-for-device 2>&1 | Out-Null
        $deadline = (Get-Date).AddSeconds($TimeoutSec * 2)
        while ((Get-Date) -lt $deadline) {
            Start-Sleep -Seconds 2
            if (((Adb shell "getprop sys.boot_completed") -join '') -match '1') { Start-Sleep -Seconds 3; break }
        }
        $id = Get-OverlayDisplayId
        Write-Step "重启后 display id = $id"
    } else {
        Write-Warn2 '不重启的话高德不会投屏。手动重启模拟器，或加 -AutoReboot 让脚本做。'
    }
}

# ---------- 3. 重启高德 ----------
function Test-CastWindow([int]$dispId) {
    $dump = Adb shell "dumpsys window windows"
    $block = @()
    foreach ($line in $dump) {
        if ($line -match '^\s*Window #') {
            if ($block.Count -gt 0) {
                $t = $block -join "`n"
                if ($t -match "mDisplayId=$dispId" -and $t -match [regex]::Escape($Package)) { return $true }
            }
            $block = @()
        }
        $block += $line
    }
    if ($block.Count -gt 0) {
        $t = $block -join "`n"
        if ($t -match "mDisplayId=$dispId" -and $t -match [regex]::Escape($Package)) { return $true }
    }
    return $false
}

if ($NoRestart) {
    Write-Step '跳过重启高德（-NoRestart）'
} else {
    Write-Step "重启 $Package ..."
    Adb shell "am force-stop $Package" | Out-Null
    Start-Sleep -Milliseconds 1500
    Adb shell "am start -n $LaunchActivity" | Out-Null
}

Write-Step "等待投屏建立（display $id，最多 $TimeoutSec 秒）..."
$deadline = (Get-Date).AddSeconds($TimeoutSec)
$ok = $false
while ((Get-Date) -lt $deadline) {
    Start-Sleep -Seconds 2
    if (Test-CastWindow -dispId $id) { $ok = $true; break }
}
if ($ok) { Write-Ok "投屏已建立：$Package 已出现在 display $id" }
else { Write-Warn2 '没等到投屏窗口。请确认已同意高德隐私协议并授予定位权限；日志：adb logcat ^| findstr PresentationMapView' }

# ---------- 3.5 仪表盘布局：小屏 / 全屏 ----------
if ($ok -and $Mode -ne 'Keep') {
    $layoutMode = if ($Mode -eq 'Full') { 2 } else { 1 }
    $layoutName = if ($Mode -eq 'Full') { '全屏' } else { '小屏' }
    Write-Step "切换仪表盘布局 -> $layoutName (mode=$layoutMode)"
    Adb shell "am broadcast -a AUTONAVI_STANDARD_BROADCAST_RECV -n $Package/com.autonavi.amapauto.adapter.internal.AmapAutoBroadcastReceiver --ei KEY_TYPE 10116 --ei EXTSCREEN_OPERATE_TYPE 0 --ei EXTSCREEN_WINDOW_INFO 1001 --ei EXTSCREEN_MODE_INFO $layoutMode" | Out-Null
    Start-Sleep -Seconds 1
    Set-Content -Path (Join-Path $PSScriptRoot '_cast_mode.txt') -Value $layoutMode -Encoding ASCII
    Write-Ok "仪表盘已切到$layoutName"
}

# ---------- 4. scrcpy ----------
if (-not $NoScrcpy) {
    if (-not $ScrcpyPath) {
        $bundledScrcpy = Join-Path $PSScriptRoot 'scrcpy\scrcpy.exe'
        if (Test-Path $bundledScrcpy) {
            $ScrcpyPath = $bundledScrcpy
        } else {
            $c = Get-Command scrcpy -ErrorAction SilentlyContinue
            if ($c) { $ScrcpyPath = $c.Source }
            else {
                foreach ($p in @('C:\scrcpy\scrcpy.exe', "$env:USERPROFILE\scrcpy\scrcpy.exe")) {
                    if (Test-Path $p) { $ScrcpyPath = $p; break }
                }
            }
        }
    }
    if ($ScrcpyPath -and (Test-Path $ScrcpyPath)) {
        Write-Step "启动 scrcpy 抓 display $id ..."
        Write-Host "    $ScrcpyPath" -ForegroundColor DarkGray
        $title = '高德仪表盘 {0}x{1}' -f $Width, $Height
        $scArgs = @('-s', $script:Serial, '--display-id', "$id", "--window-title=`"$title`"", '--no-audio')
        $proc = Start-Process -FilePath $ScrcpyPath -ArgumentList $scArgs -PassThru
        Start-Sleep -Seconds 4
        if ($proc.HasExited) {
            Write-Warn2 'scrcpy 启动后立即退出，请手动执行：'
            Write-Host ("    `"$ScrcpyPath`" " + ($scArgs -join ' ')) -ForegroundColor DarkGray
        } else {
            Write-Ok "scrcpy 窗口已启动（PID $($proc.Id)，标题：$title）"
        }
    } else {
        Write-Warn2 "找不到 scrcpy，可手动执行： scrcpy -s $script:Serial --display-id $id"
    }
}

# ---------- 5. 仪表盘叠加层 ----------
if (-not $NoOverlay) {
    $ovPath = Join-Path $PSScriptRoot '仪表盘叠加.ps1'
    if (Test-Path $ovPath) {
        $ovPidFile = Join-Path $PSScriptRoot '_overlay.pid'
        $ovRunning = $false
        if (Test-Path $ovPidFile) {
            $ovPid = 0
            $raw = (Get-Content $ovPidFile -Raw)
            if ($raw -and [int]::TryParse($raw.Trim(), [ref]$ovPid)) {
                if (Get-Process -Id $ovPid -ErrorAction SilentlyContinue) { $ovRunning = $true }
            }
        }
        if ($ovRunning) {
            Write-Step '仪表盘叠加层已在运行'
        } else {
            Write-Step '启动仪表盘叠加层...'
            Start-Process -FilePath 'powershell.exe' -ArgumentList @('-WindowStyle', 'Hidden', '-NoProfile', '-ExecutionPolicy', 'Bypass', '-File', "`"$ovPath`"") | Out-Null
            Start-Sleep -Seconds 2
            Write-Ok '叠加层已启动（会跟随 scrcpy 窗口，可用 停止叠加.bat 关闭）'
        }
    }
}

Write-Host ''
Write-Ok ('完成。仪表盘副屏 = display {0} ({1}x{2} @ {3}dpi)' -f $id, $Width, $Height, $Dpi)
Write-Host "    关闭（会询问是否连副屏一起关）:  关闭飞屏.bat" -ForegroundColor DarkGray
Write-Host "    跳过询问： -Off -KeepDisplay 保留副屏 / -Off -RemoveDisplay 直接删除" -ForegroundColor DarkGray
