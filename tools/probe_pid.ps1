param([int]$TargetPid = 0)
Add-Type @'
using System;
using System.Text;
using System.Runtime.InteropServices;
public class W2 {
    [DllImport("user32.dll")] public static extern bool IsWindowVisible(IntPtr h);
    [DllImport("user32.dll")] public static extern bool GetWindowRect(IntPtr h, out RECT r);
    [DllImport("user32.dll")] public static extern uint GetWindowThreadProcessId(IntPtr h, out uint pid);
    [DllImport("user32.dll")] public static extern bool EnumWindows(EnumProc cb, IntPtr l);
    [DllImport("user32.dll")] public static extern int GetWindowText(IntPtr h, StringBuilder s, int n);
    public delegate bool EnumProc(IntPtr h, IntPtr l);
    public struct RECT { public int Left, Top, Right, Bottom; }
}
'@
if ($TargetPid -eq 0) { $TargetPid = [int](Get-Content 'C:\Deepseek\Nav9.5.0013\_overlay.pid') }
Write-Host "probe pid=$TargetPid"
$script:found = $false
[W2]::EnumWindows({
    param($h, $l)
    $p = [uint32]0
    [void][W2]::GetWindowThreadProcessId($h, [ref]$p)
    if ($p -eq $TargetPid) {
        $sb = New-Object System.Text.StringBuilder 256
        [void][W2]::GetWindowText($h, $sb, 256)
        $r = New-Object W2+RECT
        [void][W2]::GetWindowRect($h, [ref]$r)
        Write-Host ("hwnd={0} visible={1} rect=({2},{3})-({4},{5}) title='{6}'" -f $h, [W2]::IsWindowVisible($h), $r.Left, $r.Top, $r.Right, $r.Bottom, $sb.ToString())
        $script:found = $true
    }
    return $true
}, [IntPtr]::Zero) | Out-Null
if (-not $found) { Write-Host "no window for pid $TargetPid" }
