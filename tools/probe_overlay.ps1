Add-Type @'
using System;
using System.Text;
using System.Runtime.InteropServices;
public class W {
    [DllImport("user32.dll")] public static extern bool SetForegroundWindow(IntPtr h);
    [DllImport("user32.dll")] public static extern bool ShowWindow(IntPtr h, int c);
    [DllImport("user32.dll")] public static extern bool IsWindowVisible(IntPtr h);
    [DllImport("user32.dll")] public static extern bool GetWindowRect(IntPtr h, out RECT r);
    [DllImport("user32.dll")] public static extern uint GetWindowThreadProcessId(IntPtr h, out uint pid);
    [DllImport("user32.dll")] public static extern bool EnumWindows(EnumProc cb, IntPtr l);
    [DllImport("user32.dll")] public static extern int GetWindowText(IntPtr h, StringBuilder s, int n);
    public delegate bool EnumProc(IntPtr h, IntPtr l);
    public struct RECT { public int Left, Top, Right, Bottom; }
}
'@

$scrcpy = Get-Process scrcpy -ErrorAction SilentlyContinue | Select-Object -First 1
if ($scrcpy) {
    [void][W]::ShowWindow($scrcpy.MainWindowHandle, 9)
    [void][W]::SetForegroundWindow($scrcpy.MainWindowHandle)
    Write-Host "scrcpy pid=$($scrcpy.Id) title=$($scrcpy.MainWindowTitle)"
}
Start-Sleep -Milliseconds 800

$overlayPid = [uint32](Get-Content 'C:\Deepseek\Nav9.5.0013\_overlay.pid')
Write-Host "overlay pid=$overlayPid"
$found = $false
[W]::EnumWindows({
    param($h, $l)
    $p = [uint32]0
    [void][W]::GetWindowThreadProcessId($h, [ref]$p)
    if ($p -eq $overlayPid) {
        $sb = New-Object System.Text.StringBuilder 256
        [void][W]::GetWindowText($h, $sb, 256)
        $r = New-Object W+RECT
        [void][W]::GetWindowRect($h, [ref]$r)
        Write-Host ("hwnd={0} visible={1} rect=({2},{3})-({4},{5}) title='{6}'" -f $h, [W]::IsWindowVisible($h), $r.Left, $r.Top, $r.Right, $r.Bottom, $sb.ToString())
        $script:found = $true
    }
    return $true
}, [IntPtr]::Zero) | Out-Null
if (-not $found) { Write-Host "no window found for overlay pid" }
