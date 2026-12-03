<#
.SYNOPSIS
    在 scrcpy 窗口上叠加车机仪表（MCU 图层），带阴影。

.DESCRIPTION
    行为上等同于"画进画面里"：
      · 位置/大小按 scrcpy 视频区的实际显示矩形计算（等比居中、留黑边时自动避开），
        所以缩放 scrcpy 窗口不会错位；
      · 窗口 z-order 固定紧贴在 scrcpy 窗口上方（不是 Topmost），
        scrcpy 被别的窗口盖住时，叠加层也一起被盖住；
      · 鼠标穿透（WS_EX_TRANSPARENT），不影响操作 scrcpy。

    素材由 gen_dashboard.py 从仪表原图生成：
      · alpha = max(R,G,B) 归一化 —— 黑底透明，红/绿/白图标保持实心
      · 阴影 = 紧边模糊 + 大范围柔光，保证白字压在浅色地图上也清楚

.PARAMETER Title
    scrcpy 窗口标题（通配符），默认 *高德仪表盘*

.PARAMETER VideoWidth / VideoHeight
    视频原始尺寸，默认 1920x720（= 仪表盘画面）。用于计算等比显示矩形。

.PARAMETER OffsetX / OffsetY
    叠加层整体微调（像素）。

.EXAMPLE
    .\仪表盘叠加.ps1
    .\仪表盘叠加.ps1 -ShadowOpacity 0.7
#>
[CmdletBinding()]
param(
    [string]$Title = '*高德仪表盘*',
    [int]$ProcessId = 0,
    [double]$ShadowOpacity = 1.0,
    [double]$ImageOpacity = 1.0,
    [int]$VideoWidth = 1920,
    [int]$VideoHeight = 720,
    [int]$OffsetX = 0,
    [int]$OffsetY = 0,
    [string]$Foreground = '',
    [string]$Shadow = '',
    [string]$StopFile = ''
)

$ErrorActionPreference = 'Stop'
$here = $PSScriptRoot
if (-not $Foreground) { $Foreground = Join-Path $here 'dashboard_fg.png' }
if (-not $Shadow) { $Shadow = Join-Path $here 'dashboard_shadow.png' }
if (-not $StopFile) { $StopFile = Join-Path $here '_overlay.stop' }

if (-not (Test-Path $Foreground)) { throw "缺少 $Foreground，请先运行 gen_dashboard.py 生成素材" }
if (-not (Test-Path $Shadow)) { throw "缺少 $Shadow，请先运行 gen_dashboard.py 生成素材" }

Add-Type -AssemblyName PresentationFramework
Add-Type -AssemblyName PresentationCore
Add-Type -AssemblyName WindowsBase
Add-Type -AssemblyName System.Xaml

Add-Type @'
using System;
using System.Runtime.InteropServices;
public class W32Ov {
    [DllImport("user32.dll")] public static extern bool GetClientRect(IntPtr hWnd, out RECT lpRect);
    [DllImport("user32.dll")] public static extern bool ClientToScreen(IntPtr hWnd, ref POINT lpPoint);
    [DllImport("user32.dll")] public static extern bool IsIconic(IntPtr hWnd);
    [DllImport("user32.dll")] public static extern bool IsWindowVisible(IntPtr hWnd);
    [DllImport("user32.dll")] public static extern bool IsWindow(IntPtr hWnd);
    [DllImport("user32.dll")] public static extern int GetWindowLong(IntPtr hWnd, int nIndex);
    [DllImport("user32.dll")] public static extern int SetWindowLong(IntPtr hWnd, int nIndex, int dwNewLong);
    [DllImport("user32.dll")] public static extern bool SetWindowPos(IntPtr hWnd, IntPtr hWndInsertAfter, int X, int Y, int cx, int cy, uint uFlags);
    [DllImport("user32.dll")] public static extern IntPtr GetForegroundWindow();
    [DllImport("user32.dll")] public static extern uint GetWindowThreadProcessId(IntPtr hWnd, out uint pid);
    public struct RECT { public int Left, Top, Right, Bottom; }
    public struct POINT { public int X, Y; }
}
'@

$GWL_EXSTYLE       = -20
$WS_EX_TRANSPARENT = 0x00000020
$WS_EX_NOACTIVATE  = 0x08000000
$WS_EX_TOOLWINDOW  = 0x00000080
$SWP_NOACTIVATE    = 0x0010
$SWP_SHOWWINDOW    = 0x0040
$HWND_TOPMOST      = [IntPtr](-1)

function Get-TargetWindow {
    if ($ProcessId -ne 0) {
        $p = Get-Process -Id $ProcessId -ErrorAction SilentlyContinue
        if ($p -and $p.MainWindowHandle -ne [IntPtr]::Zero) { return $p.MainWindowHandle }
        return [IntPtr]::Zero
    }
    $candidates = Get-Process -Name scrcpy -ErrorAction SilentlyContinue | Where-Object {
        $_.MainWindowHandle -ne [IntPtr]::Zero -and $_.MainWindowTitle -like $Title
    }
    $p = $candidates | Select-Object -First 1
    if ($p) { return $p.MainWindowHandle }
    return [IntPtr]::Zero
}

function New-Image($path, $opacity) {
    $bmp = New-Object System.Windows.Media.Imaging.BitmapImage
    $bmp.BeginInit()
    $bmp.UriSource = New-Object System.Uri($path)
    $bmp.CacheOption = [System.Windows.Media.Imaging.BitmapCacheOption]::OnLoad
    $bmp.EndInit()
    $bmp.Freeze()
    $img = New-Object System.Windows.Controls.Image
    $img.Source = $bmp
    $img.Stretch = [System.Windows.Media.Stretch]::Fill
    $img.Opacity = $opacity
    $img.IsHitTestVisible = $false
    [System.Windows.Media.RenderOptions]::SetBitmapScalingMode($img, [System.Windows.Media.BitmapScalingMode]::HighQuality)
    return $img
}

$win = New-Object System.Windows.Window
$win.WindowStyle = [System.Windows.WindowStyle]::None
$win.AllowsTransparency = $true
$win.Background = [System.Windows.Media.Brushes]::Transparent
$win.Topmost = $true
$win.ShowInTaskbar = $false
$win.ShowActivated = $false
$win.ResizeMode = [System.Windows.ResizeMode]::NoResize
$win.Focusable = $false
$win.Width = $VideoWidth
$win.Height = $VideoHeight
$win.Left = -10000
$win.Top = -10000

$grid = New-Object System.Windows.Controls.Grid
$grid.Background = [System.Windows.Media.Brushes]::Transparent
$grid.IsHitTestVisible = $false
[void]$grid.Children.Add((New-Image $Shadow $ShadowOpacity))
[void]$grid.Children.Add((New-Image $Foreground $ImageOpacity))
$win.Content = $grid

$win.Show()

$helper = New-Object System.Windows.Interop.WindowInteropHelper($win)
$hwnd = $helper.Handle
$ex = [W32Ov]::GetWindowLong($hwnd, $GWL_EXSTYLE)
[void][W32Ov]::SetWindowLong($hwnd, $GWL_EXSTYLE, ($ex -bor $WS_EX_TRANSPARENT -bor $WS_EX_NOACTIVATE -bor $WS_EX_TOOLWINDOW))

$pidFile = Join-Path $here '_overlay.pid'
Set-Content -Path $pidFile -Value $PID -Encoding ASCII
Remove-Item $StopFile -ErrorAction SilentlyContinue

$script:lastTarget = [IntPtr]::Zero
$script:missCount = 0
$script:visible = $true
$aspect = [double]$VideoWidth / [double]$VideoHeight

function Sync-Position {
    if (Test-Path $StopFile) { $win.Close(); return }

    $target = Get-TargetWindow
    if ($target -eq [IntPtr]::Zero -or -not [W32Ov]::IsWindow($target) -or [W32Ov]::IsIconic($target) -or -not [W32Ov]::IsWindowVisible($target)) {
        $script:missCount++
        if ($script:visible) {
            $win.Visibility = [System.Windows.Visibility]::Hidden
            $script:visible = $false
        }
        if ($script:lastTarget -eq [IntPtr]::Zero) {
            if ($script:missCount -gt 500) { $win.Close() }   # 最多等 60 秒窗口出现
        } else {
            if ($script:missCount -gt 25) { $win.Close() }    # 窗口消失 5 秒后退出
        }
        return
    }
    $script:missCount = 0

    # 只有 scrcpy 是前台窗口时才显示；被别的窗口盖住/切走时一起隐藏
    $fg = [W32Ov]::GetForegroundWindow()
    $fgPid = [uint32]0
    [void][W32Ov]::GetWindowThreadProcessId($fg, [ref]$fgPid)
    $tPid = [uint32]0
    [void][W32Ov]::GetWindowThreadProcessId($target, [ref]$tPid)
    if ($fgPid -ne $tPid) {
        if ($script:visible) {
            $win.Visibility = [System.Windows.Visibility]::Hidden
            $script:visible = $false
        }
        return
    }
    if (-not $script:visible) {
        $win.Visibility = [System.Windows.Visibility]::Visible
        $script:visible = $true
    }

    $rc = New-Object W32Ov+RECT
    [void][W32Ov]::GetClientRect($target, [ref]$rc)
    $cw = $rc.Right - $rc.Left
    $ch = $rc.Bottom - $rc.Top
    if ($cw -le 0 -or $ch -le 0) { return }

    # 按视频原始比例在客户区内等比居中，避开 scrcpy 的留黑边
    $vw = $cw
    $vh = [int][math]::Round($cw / $aspect)
    if ($vh -gt $ch) {
        $vh = $ch
        $vw = [int][math]::Round($ch * $aspect)
    }
    if ($vw -le 0 -or $vh -le 0) { return }
    $vx = [int][math]::Round(($cw - $vw) / 2.0)
    $vy = [int][math]::Round(($ch - $vh) / 2.0)

    $pt = New-Object W32Ov+POINT
    $pt.X = 0; $pt.Y = 0
    [void][W32Ov]::ClientToScreen($target, [ref]$pt)

    # 前台时置顶显示，保证压在 scrcpy 之上
    [void][W32Ov]::SetWindowPos($hwnd, $HWND_TOPMOST, ($pt.X + $vx + $OffsetX), ($pt.Y + $vy + $OffsetY), $vw, $vh, ($SWP_NOACTIVATE -bor $SWP_SHOWWINDOW))
    $script:lastTarget = $target
}

$timer = New-Object System.Windows.Threading.DispatcherTimer
$timer.Interval = [TimeSpan]::FromMilliseconds(100)
$timer.Add_Tick({ Sync-Position })
$timer.Start()

Sync-Position

$win.Add_Closed({
    $timer.Stop()
    Remove-Item $pidFile -ErrorAction SilentlyContinue
})

[System.Windows.Threading.Dispatcher]::Run()
