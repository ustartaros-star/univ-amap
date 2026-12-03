param(
    [string]$OutPrefix = 'univ-9513\shots\fr',
    [int]$Seconds = 5,
    [int]$DisplayId = 1,
    [string]$Serial = 'emulator-5554'
)
# Records the display into a mkv with a tiny window and extracts several frames,
# so short-lived UI states (e.g. the HMI start panel) can be inspected.
$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
$ws = Split-Path -Parent $root
$scrcpy = Join-Path $ws 'scrcpy\scrcpy.exe'
$py = 'E:\Software\python3135\python.exe'
$mkv = Join-Path $root 'shots\_frames_rec.mkv'
$TITLE = 'FRAMES_REC_TMP'
$prefix = Join-Path $ws $OutPrefix

Add-Type @"
using System;
using System.Text;
using System.Runtime.InteropServices;
public class FRec {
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
$args = @('-s', $Serial, "--display-id=$DisplayId", '--no-audio', "--record=$mkv", '--record-format=mkv',
    "--window-title=$TITLE", '--window-width=240', '--window-height=135',
    '--window-borderless', '--window-x=8', '--window-y=8')
$p = Start-Process -FilePath $scrcpy -ArgumentList $args -PassThru `
    -RedirectStandardOutput (Join-Path $root 'shots\_fr.out') -RedirectStandardError (Join-Path $root 'shots\_fr.err')
Start-Sleep -Milliseconds 1200
# caller can use the exported marker: we just record for the requested time
Start-Sleep -Seconds ([Math]::Max(1, $Seconds - 1))
$hwnd = [FRec]::Find($TITLE)
if ($hwnd -ne [IntPtr]::Zero) { [void][FRec]::PostMessage($hwnd, 0x0010, [IntPtr]::Zero, [IntPtr]::Zero) }
$deadline = (Get-Date).AddSeconds(8)
while ((Get-Date) -lt $deadline -and -not $p.HasExited) { Start-Sleep -Milliseconds 200 }
if (-not $p.HasExited) { Stop-Process -Id $p.Id -Force -ErrorAction SilentlyContinue }
Start-Sleep -Milliseconds 400
if (-not (Test-Path $mkv)) { Write-Host 'NO REC'; exit 1 }
$pyCode = @"
import cv2, sys
cap = cv2.VideoCapture(r'$mkv')
frames = []
while True:
    ok, f = cap.read()
    if not ok: break
    frames.append(f)
print('frames', len(frames))
if not frames: sys.exit(1)
n = len(frames)
picks = sorted(set([0, int(n*0.15), int(n*0.3), int(n*0.5), int(n*0.75), n-1]))
for i, idx in enumerate(picks):
    p = r'$prefix' + '_%d.png' % i
    cv2.imwrite(p, frames[idx])
    print('saved', p, 'frame', idx, '/', n)
"@
$tmp = Join-Path $root 'shots\_fr.py'
Set-Content -Path $tmp -Value $pyCode -Encoding UTF8
& $py $tmp
