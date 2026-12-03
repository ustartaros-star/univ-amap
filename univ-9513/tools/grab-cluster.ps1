param(
    [string]$Out = 'shots\cluster.png',
    [switch]$Restart,
    [int]$DisplayId = 1,
    [string]$Serial = 'emulator-5554',
    [int]$WaitMs = 1200,
    [int]$WindowWidth = 1920,
    [int]$WindowHeight = 720
)
$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent (Split-Path -Parent $PSScriptRoot)
$scrcpy = Join-Path $root 'scrcpy\scrcpy.exe'
$outPath = Join-Path $root $Out
$logOut = Join-Path $root 'shots\scrcpy.out.txt'
$logErr = Join-Path $root 'shots\scrcpy.err.txt'
$TITLE = 'AMAP_CLUSTER_CAP'

Add-Type -AssemblyName System.Drawing
Add-Type @"
using System;
using System.Text;
using System.Runtime.InteropServices;
public class WinCap {
    public delegate bool EnumWindowsProc(IntPtr hWnd, IntPtr lParam);
    [DllImport("user32.dll")] public static extern bool EnumWindows(EnumWindowsProc cb, IntPtr lParam);
    [DllImport("user32.dll", CharSet=CharSet.Unicode)] public static extern int GetWindowText(IntPtr hWnd, StringBuilder text, int count);
    [DllImport("user32.dll")] public static extern int GetWindowTextLength(IntPtr hWnd);
    [DllImport("user32.dll")] public static extern bool GetWindowRect(IntPtr h, out RECT r);
    [DllImport("user32.dll")] public static extern bool SetForegroundWindow(IntPtr h);
    [DllImport("user32.dll")] public static extern bool ShowWindow(IntPtr h, int cmd);
    [DllImport("user32.dll")] public static extern bool SetWindowPos(IntPtr h, IntPtr after, int x, int y, int cx, int cy, uint flags);
    [StructLayout(LayoutKind.Sequential)] public struct RECT { public int Left, Top, Right, Bottom; }
    public static IntPtr Find(string title) {
        IntPtr found = IntPtr.Zero;
        EnumWindows((h, l) => {
            int len = GetWindowTextLength(h);
            if (len == 0) return true;
            var sb = new StringBuilder(len + 2);
            GetWindowText(h, sb, sb.Capacity);
            if (sb.ToString() == title) { found = h; return false; }
            return true;
        }, IntPtr.Zero);
        return found;
    }
}
"@

$hwnd = [WinCap]::Find($TITLE)
if ($Restart -or $hwnd -eq [IntPtr]::Zero) {
    Get-Process scrcpy -ErrorAction SilentlyContinue | Stop-Process -Force -ErrorAction SilentlyContinue
    Start-Sleep -Milliseconds 500
    $scArgs = @('-s', $Serial, "--display-id=$DisplayId", '--no-audio', "--window-title=$TITLE",
        "--window-width=$WindowWidth", "--window-height=$WindowHeight", '--window-x=0', '--window-y=0', '--always-on-top')
    $p = Start-Process -FilePath $scrcpy -ArgumentList $scArgs -PassThru -RedirectStandardOutput $logOut -RedirectStandardError $logErr
    $deadline = (Get-Date).AddSeconds(25)
    while ((Get-Date) -lt $deadline) {
        Start-Sleep -Milliseconds 500
        $hwnd = [WinCap]::Find($TITLE)
        if ($hwnd -ne [IntPtr]::Zero) { break }
    }
}
if ($hwnd -eq [IntPtr]::Zero) {
    Write-Host 'NO SCRCPY WINDOW'
    Get-Content $logErr -ErrorAction SilentlyContinue | Select-Object -Last 10
    exit 1
}
Start-Sleep -Milliseconds $WaitMs
[void][WinCap]::ShowWindow($hwnd, 5)
[void][WinCap]::SetWindowPos($hwnd, [IntPtr](-1), 0, 0, $WindowWidth, $WindowHeight, 0x0040) # SWP_SHOWWINDOW
[void][WinCap]::SetForegroundWindow($hwnd)
Start-Sleep -Milliseconds 700
$r = New-Object WinCap+RECT
[void][WinCap]::GetWindowRect($hwnd, [ref]$r)
$wd = $r.Right - $r.Left; $ht = $r.Bottom - $r.Top
Write-Host "window rect: $($r.Left),$($r.Top) ${wd}x${ht}"
$bmp = New-Object System.Drawing.Bitmap($wd, $ht)
$g = [System.Drawing.Graphics]::FromImage($bmp)
$g.CopyFromScreen($r.Left, $r.Top, 0, 0, (New-Object System.Drawing.Size($wd, $ht)))
$dir = Split-Path -Parent $outPath
if (-not (Test-Path $dir)) { New-Item -ItemType Directory -Force -Path $dir | Out-Null }
$bmp.Save($outPath, [System.Drawing.Imaging.ImageFormat]::Png)
$g.Dispose(); $bmp.Dispose()
Write-Host "saved $outPath (${wd}x${ht})"
