param(
    [int]$Seconds = 4,
    [string]$Out = 'shots\cluster.mkv',
    [string]$Png = 'shots\cluster.png',
    [int]$DisplayId = 1,
    [string]$Serial = 'emulator-5554'
)
$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent (Split-Path -Parent $PSScriptRoot)
$scrcpy = Join-Path $root 'scrcpy\scrcpy.exe'
$py = 'E:\Software\python3135\python.exe'
$outPath = Join-Path $root $Out
$pngPath = Join-Path $root $Png
$logOut = Join-Path $root 'shots\scrcpy.out.txt'
$logErr = Join-Path $root 'shots\scrcpy.err.txt'

Get-Process scrcpy -ErrorAction SilentlyContinue | Stop-Process -Force -ErrorAction SilentlyContinue
Start-Sleep -Milliseconds 400
if (Test-Path $outPath) { Remove-Item $outPath -Force }

$args = @('-s', $Serial, "--display-id=$DisplayId", '--no-playback', '--no-audio', '--record-format=mkv', "--record=$outPath")
$p = Start-Process -FilePath $scrcpy -ArgumentList $args -PassThru -RedirectStandardOutput $logOut -RedirectStandardError $logErr -WindowStyle Hidden
Start-Sleep -Seconds $Seconds
if (-not $p.HasExited) { Stop-Process -Id $p.Id -Force -ErrorAction SilentlyContinue }
Get-Process scrcpy -ErrorAction SilentlyContinue | Stop-Process -Force -ErrorAction SilentlyContinue
Start-Sleep -Milliseconds 800

if (-not (Test-Path $outPath)) { Write-Host "NO RECORD FILE"; Get-Content $logErr -ErrorAction SilentlyContinue | Select-Object -First 20; exit 1 }
$pyCode = @"
import cv2, sys
cap = cv2.VideoCapture(r'$outPath')
n = int(cap.get(cv2.CAP_PROP_FRAME_COUNT))
ok = False
frame = None
i = 0
while True:
    ret, f = cap.read()
    if not ret: break
    frame = f
    ok = True
    i += 1
print('frames read:', i, 'reported:', n)
if ok:
    cv2.imwrite(r'$pngPath', frame)
    print('saved', r'$pngPath', frame.shape)
else:
    print('FAILED to decode')
    sys.exit(1)
"@
Set-Content -Path (Join-Path $root 'shots\_cv.py') -Value $pyCode -Encoding UTF8
& $py (Join-Path $root 'shots\_cv.py')
