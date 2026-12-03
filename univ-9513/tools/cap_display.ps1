param(
    [int]$DisplayId = 1,
    [string]$Out = '',
    [int]$Seconds = 3,
    [string]$Serial = 'emulator-5554',
    [int]$W = 1920,
    [int]$H = 720
)
# Capture a (secondary) display by recording it with scrcpy and extracting the last frame.
$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
$ws = Split-Path -Parent $root
$scrcpy = Join-Path $ws 'scrcpy\scrcpy.exe'
if (-not (Test-Path $scrcpy)) { throw "scrcpy not found: $scrcpy" }
if (-not $Out) { $Out = Join-Path $root ("shots\disp{0}.png" -f $DisplayId) }
$mkv = Join-Path $root ("shots\_cap{0}.mkv" -f $DisplayId)
$py = 'python'
$TITLE = 'DSH_CAP_TMP'

Add-Type @"
using System;
using System.Text;
using System.Runtime.InteropServices;
public class DshCap {
    public delegate bool EnumWindowsProc(IntPtr hWnd, IntPtr lParam);
    [DllImport("user32.dll")] public static extern bool EnumWindows(EnumWindowsProc cb, IntPtr lParam);
    [DllImport("user32.dll", CharSet=CharSet.Unicode)] public static extern int GetWindowText(IntPtr hWnd, StringBuilder text, int count);
    [DllImport("user32.dll")] public static extern int GetWindowTextLength(IntPtr hWnd);
    [DllImport("user32.dll")] public static extern bool PostMessage(IntPtr h, uint msg, IntPtr w, IntPtr l);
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

Get-Process scrcpy -ErrorAction SilentlyContinue | Where-Object { $_.MainWindowTitle -eq $TITLE } | Stop-Process -Force -ErrorAction SilentlyContinue
if (Test-Path $mkv) { Remove-Item $mkv -Force }
$sargs = @('-s', $Serial, "--display-id=$DisplayId", '--no-audio',
    "--record=$mkv", '--record-format=mkv',
    "--window-title=$TITLE", '--window-width=240', '--window-height=135',
    '--window-borderless', '--window-x=8', '--window-y=8')
$p = Start-Process -FilePath $scrcpy -ArgumentList $sargs -PassThru `
    -RedirectStandardOutput (Join-Path $root 'shots\_cap.out') `
    -RedirectStandardError (Join-Path $root 'shots\_cap.err')
Start-Sleep -Milliseconds 1500
Start-Sleep -Seconds ([Math]::Max(1, $Seconds))
$hwnd = [DshCap]::Find($TITLE)
if ($hwnd -ne [IntPtr]::Zero) { [void][DshCap]::PostMessage($hwnd, 0x0010, [IntPtr]::Zero, [IntPtr]::Zero) }
$deadline = (Get-Date).AddSeconds(10)
while ((Get-Date) -lt $deadline -and -not $p.HasExited) { Start-Sleep -Milliseconds 200 }
if (-not $p.HasExited) { Stop-Process -Id $p.Id -Force -ErrorAction SilentlyContinue }
Start-Sleep -Milliseconds 500
if (-not (Test-Path $mkv)) { Write-Host 'NO REC'; Get-Content (Join-Path $root 'shots\_cap.err') -ErrorAction SilentlyContinue | Select-Object -Last 5; exit 1 }
$pyCode = @"
import cv2, sys
cap = cv2.VideoCapture(r'$mkv')
frame = None; i = 0
while True:
    ok, f = cap.read()
    if not ok: break
    frame = f; i += 1
print('frames', i, 'size', None if frame is None else frame.shape)
if frame is None: sys.exit(1)
cv2.imwrite(r'$Out', frame)
print('saved', r'$Out')
"@
$tmp = Join-Path $root 'shots\_cap.py'
Set-Content -Path $tmp -Value $pyCode -Encoding UTF8
& $py $tmp
