param(
    [string]$Out = 'univ-9513\shots\cluster_rec.png',
    [int]$Seconds = 5,
    [string]$Serial = 'emulator-5554',
    [int]$DisplayId = 1,
    [switch]$KeepWindow
)
# Records the cluster display (display 1) with a tiny scrcpy window, closes it
# gracefully and extracts a full-resolution frame - so no big window is needed.
$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
$ws = Split-Path -Parent $root
$scrcpy = Join-Path $ws 'scrcpy\scrcpy.exe'
$py = 'E:\Software\python3135\python.exe'
$mkv = Join-Path $root 'shots\_rec_cluster.mkv'
$png = Join-Path $ws $Out
$TITLE = 'CLUSTER_REC_TMP'

Add-Type @"
using System;
using System.Text;
using System.Runtime.InteropServices;
public class RecWin {
    public delegate bool EnumWindowsProc(IntPtr hWnd, IntPtr lParam);
    [DllImport("user32.dll")] public static extern bool EnumWindows(EnumWindowsProc cb, IntPtr lParam);
    [DllImport("user32.dll", CharSet=CharSet.Unicode)] public static extern int GetWindowText(IntPtr hWnd, StringBuilder text, int count);
    [DllImport("user32.dll")] public static extern int GetWindowTextLength(IntPtr hWnd);
    [DllImport("user32.dll")] public static extern bool PostMessage(IntPtr h, uint msg, IntPtr w, IntPtr l);
    [DllImport("user32.dll")] public static extern bool SetWindowPos(IntPtr h, IntPtr after, int x, int y, int cx, int cy, uint flags);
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

$args = @('-s', $Serial, "--display-id=$DisplayId", '--no-audio', "--record=$mkv", '--record-format=mkv',
    "--window-title=$TITLE", '--window-width=320', '--window-height=180',
    '--window-borderless', '--always-on-top', '--window-x=8', '--window-y=8')
$p = Start-Process -FilePath $scrcpy -ArgumentList $args -PassThru `
    -RedirectStandardOutput (Join-Path $root 'shots\_rec.out') `
    -RedirectStandardError (Join-Path $root 'shots\_rec.err')
Start-Sleep -Seconds $Seconds
# graceful close so the mkv is finalized
$hwnd = [RecWin]::Find($TITLE)
if ($hwnd -ne [IntPtr]::Zero) { [void][RecWin]::PostMessage($hwnd, 0x0010, [IntPtr]::Zero, [IntPtr]::Zero) }
$deadline = (Get-Date).AddSeconds(8)
while ((Get-Date) -lt $deadline -and -not $p.HasExited) { Start-Sleep -Milliseconds 200 }
if (-not $p.HasExited) { Stop-Process -Id $p.Id -Force -ErrorAction SilentlyContinue }
Start-Sleep -Milliseconds 500

if (-not (Test-Path $mkv)) { Write-Host 'NO RECORDING'; Get-Content (Join-Path $root 'shots\_rec.err') | Select-Object -Last 5; exit 1 }
$pyCode = @"
import cv2, sys
cap = cv2.VideoCapture(r'$mkv')
n = int(cap.get(cv2.CAP_PROP_FRAME_COUNT))
frame = None; i = 0
while True:
    ret, f = cap.read()
    if not ret: break
    frame = f; i += 1
print('frames:', i, 'reported:', n, 'size:', None if frame is None else frame.shape)
if frame is None:
    sys.exit(1)
cv2.imwrite(r'$png', frame)
print('saved', r'$png')
"@
$tmp = Join-Path $root 'shots\_rec.py'
Set-Content -Path $tmp -Value $pyCode -Encoding UTF8
& $py $tmp

