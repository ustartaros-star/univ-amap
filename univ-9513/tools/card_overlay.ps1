# 高德飞屏 - 主屏导航卡片镜像叠加层
#
# 作用：把主屏（display 0）左上角的导航信息卡（含路口放大图 / ETA）实时镜像到
#       投屏仪表盘窗口（scrcpy 窗口）的指定位置，并自动裁掉卡片以外的地图背景。
#
# 依赖：两个 scrcpy 窗口
#   1) 仪表盘窗口：--display-id=1（标题 AMAP_CLUSTER_CAP）
#   2) 镜像源窗口：--display-id=0 --crop=512:640:0:0 --window-borderless（标题 AMAP_CARD_SRC）
#
# 用法： 卡片叠加.ps1
#        卡片叠加.ps1 -CardX 1400 -CardY 40 -Fps 20
param(
    [string]$ClusterTitle = 'AMAP_CLUSTER_CAP',
    [string]$SourceTitle = 'AMAP_CARD_SRC',
    [int]$VideoWidth = 1920,
    [int]$VideoHeight = 720,
    [int]$CropW = 512,
    [int]$CropH = 640,
    [int]$CardX = 1400,
    [int]$CardY = 40,
    [int]$Fps = 20,
    [switch]$HideWhenUnfocused,
    [string]$StopFile = ''
)
$ErrorActionPreference = 'Stop'
$here = $PSScriptRoot
if (-not $StopFile) { $StopFile = Join-Path $here '_card_overlay.stop' }

Add-Type -AssemblyName PresentationFramework
Add-Type -AssemblyName PresentationCore
Add-Type -AssemblyName WindowsBase
Add-Type -AssemblyName System.Drawing

Add-Type -ReferencedAssemblies System.Drawing -TypeDefinition @'
using System;
using System.Drawing;
using System.Drawing.Imaging;
using System.Runtime.InteropServices;

public class CardCap {
    [DllImport("user32.dll")] public static extern bool GetClientRect(IntPtr hWnd, out RECT r);
    [DllImport("user32.dll")] public static extern bool ClientToScreen(IntPtr hWnd, ref POINT p);
    [DllImport("user32.dll")] public static extern bool IsWindow(IntPtr h);
    [DllImport("user32.dll")] public static extern bool IsWindowVisible(IntPtr h);
    [DllImport("user32.dll")] public static extern bool IsIconic(IntPtr h);
    [DllImport("user32.dll")] public static extern IntPtr GetForegroundWindow();
    [DllImport("user32.dll")] public static extern uint GetWindowThreadProcessId(IntPtr h, out uint pid);
    [DllImport("user32.dll")] public static extern bool GetWindowRect(IntPtr h, out RECT r);

    [StructLayout(LayoutKind.Sequential)] public struct RECT { public int Left, Top, Right, Bottom; }
    [StructLayout(LayoutKind.Sequential)] public struct POINT { public int X, Y; }

    // capture the client area of hwnd into dst (BGRA, stride = w*4)
    public static bool Capture(IntPtr hwnd, int w, int h, byte[] dst) {
        RECT rc;
        if (!GetClientRect(hwnd, out rc)) return false;
        POINT p = new POINT(); p.X = 0; p.Y = 0;
        if (!ClientToScreen(hwnd, ref p)) return false;
        using (Bitmap bmp = new Bitmap(w, h, PixelFormat.Format32bppArgb)) {
            using (Graphics g = Graphics.FromImage(bmp)) {
                g.CopyFromScreen(p.X, p.Y, 0, 0, new Size(w, h), CopyPixelOperation.SourceCopy);
            }
            BitmapData d = bmp.LockBits(new Rectangle(0, 0, w, h), ImageLockMode.ReadOnly, PixelFormat.Format32bppArgb);
            try { Marshal.Copy(d.Scan0, dst, 0, w * h * 4); }
            finally { bmp.UnlockBits(d); }
        }
        return true;
    }

    static int MaxRun(byte[] src, int w, int y, Func<byte, byte, byte, bool> test, out int start) {
        int best = 0, bx = -1, run = 0, sx = 0;
        for (int x = 0; x < w; x++) {
            int i = (y * w + x) * 4;
            bool ok = test(src[i], src[i + 1], src[i + 2]);
            if (ok) { if (run == 0) sx = x; run++; if (run > best) { best = run; bx = sx; } }
            else run = 0;
        }
        start = bx;
        return best;
    }

    // Build premultiplied BGRA (Pbgra32) output with only the navigation card opaque.
    // returns card bottom y, or -1 when no card detected
    public static int Mask(byte[] src, int w, int h, byte[] dst) {
        int total = w * h * 4;
        int headerRow = -1;
        for (int y = 0; y < Math.Min(220, h); y++) {
            int st;
            if (MaxRun(src, w, y, (b, g, rr) => b <= 52 && g <= 52 && rr <= 52, out st) > 280) { headerRow = y; break; }
        }
        int bandTop = -1, x0 = -1, x1 = -1;
        if (headerRow >= 0) {
            for (int y = headerRow + 40; y < h; y++) {
                int st, r = MaxRun(src, w, y, (b, g, rr) => b >= 240 && g >= 240 && rr >= 240, out st);
                if (r > 380) { bandTop = y; x0 = st; x1 = st + r - 1; break; }
            }
        }
        if (bandTop < 0) { for (int i = 0; i < total; i++) dst[i] = 0; return -1; }

        int bw = x1 - x0 + 1;
        double need = 0.35 * bw;
        int bottom = bandTop, low = 0;
        for (int y = bandTop; y < h; y++) {
            int whiteCnt = 0;
            for (int x = x0; x <= x1; x++) {
                int i = (y * w + x) * 4;
                if (src[i] >= 240 && src[i + 1] >= 240 && src[i + 2] >= 240) whiteCnt++;
            }
            if (whiteCnt > need) { bottom = y; low = 0; }
            else { low++; if (low >= 3) break; }
        }
        int top = Math.Max(0, headerRow - 18);
        int lx = Math.Max(0, x0 - 2), rx = Math.Min(w - 1, x1 + 2);
        for (int y = 0; y < h; y++) {
            bool rowOn = (y >= top && y <= bottom + 2);
            int rowBase = y * w;
            for (int x = 0; x < w; x++) {
                int i = (rowBase + x) * 4;
                if (rowOn && x >= lx && x <= rx) {
                    dst[i] = src[i]; dst[i + 1] = src[i + 1]; dst[i + 2] = src[i + 2]; dst[i + 3] = 255;
                }
                else { dst[i] = 0; dst[i + 1] = 0; dst[i + 2] = 0; dst[i + 3] = 0; }
            }
        }
        return bottom;
    }

    public static IntPtr FindByTitle(string title) {
        IntPtr found = IntPtr.Zero;
        foreach (System.Diagnostics.Process p in System.Diagnostics.Process.GetProcesses()) {
            try {
                if (p.MainWindowHandle != IntPtr.Zero && p.MainWindowTitle == title) { found = p.MainWindowHandle; break; }
            } catch { }
        }
        return found;
    }
}
'@

function Find-Win([string]$title) {
    $p = Get-Process -ErrorAction SilentlyContinue | Where-Object {
        $_.MainWindowHandle -ne [IntPtr]::Zero -and $_.MainWindowTitle -eq $title
    } | Select-Object -First 1
    if ($p) { return $p.MainWindowHandle }
    return [IntPtr]::Zero
}

# ---------------- overlay window ----------------
$win = New-Object System.Windows.Window
$win.WindowStyle = [System.Windows.WindowStyle]::None
$win.AllowsTransparency = $true
$win.Background = [System.Windows.Media.Brushes]::Transparent
$win.Topmost = $true
$win.ShowInTaskbar = $false
$win.ShowActivated = $false
$win.ResizeMode = [System.Windows.ResizeMode]::NoResize
$win.Focusable = $false
$win.Left = -10000; $win.Top = -10000
$win.Width = $CropW; $win.Height = $CropH

$wb = New-Object System.Windows.Media.Imaging.WriteableBitmap($CropW, $CropH, 96, 96, ([System.Windows.Media.PixelFormats]::Pbgra32), $null)
$img = New-Object System.Windows.Controls.Image
$img.Source = $wb
$img.Stretch = [System.Windows.Media.Stretch]::Fill
$img.IsHitTestVisible = $false
[System.Windows.Media.RenderOptions]::SetBitmapScalingMode($img, [System.Windows.Media.BitmapScalingMode]::HighQuality)
$win.Content = $img
$win.Show()

$script:src = New-Object byte[] ($CropW * $CropH * 4)
$script:dst = New-Object byte[] ($CropW * $CropH * 4)
$script:rect = New-Object System.Windows.Int32Rect(0, 0, $CropW, $CropH)
$script:miss = 0
$script:visible = $true
$script:srcHwnd = [IntPtr]::Zero

function Hide-Overlay {
    if ($script:visible) { $win.Visibility = [System.Windows.Visibility]::Hidden; $script:visible = $false }
}
function Show-Overlay {
    if (-not $script:visible) { $win.Visibility = [System.Windows.Visibility]::Visible; $script:visible = $true }
}

$timer = New-Object System.Windows.Threading.DispatcherTimer
$timer.Interval = [TimeSpan]::FromMilliseconds([int](1000 / [Math]::Max(1, $Fps)))
$timer.Add_Tick({
    if (Test-Path $StopFile) { $win.Close(); return }

    $cluster = Find-Win $ClusterTitle
    if ($cluster -eq [IntPtr]::Zero -or -not [CardCap]::IsWindow($cluster) -or -not [CardCap]::IsWindowVisible($cluster) -or [CardCap]::IsIconic($cluster)) {
        $script:miss++
        Hide-Overlay
        if ($script:miss -gt 100) { $win.Close() }
        return
    }
    $script:miss = 0

    if ($HideWhenUnfocused) {
        $fg = [CardCap]::GetForegroundWindow()
        $a = [uint32]0; $b = [uint32]0
        [void][CardCap]::GetWindowThreadProcessId($fg, [ref]$a)
        [void][CardCap]::GetWindowThreadProcessId($cluster, [ref]$b)
        if ($a -ne $b) { Hide-Overlay; return }
    }

    if ($script:srcHwnd -eq [IntPtr]::Zero -or -not [CardCap]::IsWindow($script:srcHwnd)) {
        $script:srcHwnd = Find-Win $SourceTitle
        if ($script:srcHwnd -eq [IntPtr]::Zero) { Hide-Overlay; return }
    }
    if (-not [CardCap]::IsWindowVisible($script:srcHwnd)) { Hide-Overlay; return }

    if (-not [CardCap]::Capture($script:srcHwnd, $CropW, $CropH, $script:src)) { Hide-Overlay; return }
    $bottom = [CardCap]::Mask($script:src, $CropW, $CropH, $script:dst)
    if ($bottom -lt 0) { Hide-Overlay; return }

    $wb.WritePixels($script:rect, $script:dst, $CropW * 4, 0)

    # geometry: scale between video pixels and client pixels of the cluster window
    $rc = New-Object CardCap+RECT
    [void][CardCap]::GetClientRect($cluster, [ref]$rc)
    $cw = $rc.Right - $rc.Left; $ch = $rc.Bottom - $rc.Top
    if ($cw -le 0 -or $ch -le 0) { return }
    $aspect = [double]$VideoWidth / [double]$VideoHeight
    $vw = $cw; $vh = [int][math]::Round($cw / $aspect)
    if ($vh -gt $ch) { $vh = $ch; $vw = [int][math]::Round($ch * $aspect) }
    $vx = [int][math]::Round(($cw - $vw) / 2.0); $vy = [int][math]::Round(($ch - $vh) / 2.0)
    $scale = [double]$vw / [double]$VideoWidth
    $ow = [int][math]::Round($CropW * $scale); $oh = [int][math]::Round($CropH * $scale)

    $pt = New-Object CardCap+POINT
    [void][CardCap]::ClientToScreen($cluster, [ref]$pt)
    $win.Width = $ow; $win.Height = $oh
    $win.Left = $pt.X + $vx + [int][math]::Round($CardX * $scale)
    $win.Top = $pt.Y + $vy + [int][math]::Round($CardY * $scale)
    Show-Overlay
})
$timer.Start()

$pidFile = Join-Path $here '_card_overlay.pid'
Set-Content -Path $pidFile -Value $PID -Encoding ASCII
Remove-Item $StopFile -ErrorAction SilentlyContinue

$win.Add_Closed({
    $timer.Stop()
    Remove-Item $pidFile -ErrorAction SilentlyContinue
})

[System.Windows.Threading.Dispatcher]::Run()

