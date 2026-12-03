param(
    [Parameter(Mandatory = $true)][string]$Patch,
    [Parameter(Mandatory = $true)][string]$Name,
    [switch]$SkipNav,
    [switch]$NoRestart
)
$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot            # ...\univ-9513
$ws = Split-Path -Parent $root                      # ...\default-workspace
$adb = Join-Path $ws 'scrcpy\adb.exe'
$py = 'E:\Software\python3135\python.exe'
$work = Join-Path $root 'work'
$shots = Join-Path $root 'shots'
New-Item -ItemType Directory -Force -Path $work, $shots | Out-Null
$srcApk = Join-Path $work 'source.apk'
if (-not (Test-Path $srcApk)) { throw "missing $srcApk (copy the pristine APK there)" }

$baseMs = Join-Path $root 'apk\assets\res\HmiRes\MultipleScreen.json'
$msOut = Join-Path $work "ms_$Name.json"
$apkOut = Join-Path $work "test_$Name.apk"

Write-Host "[1/6] edit MultipleScreen.json"
& $py (Join-Path $root 'tools\edit_ms.py') $baseMs $msOut $Patch
if ($LASTEXITCODE -ne 0) { throw 'edit_ms failed' }

Write-Host "[2/6] patch apk"
$sw = [Diagnostics.Stopwatch]::StartNew()
& $py (Join-Path $root 'tools\patch_apk.py') $srcApk $apkOut 'assets/res/HmiRes/MultipleScreen.json' $msOut
if ($LASTEXITCODE -ne 0) { throw 'patch_apk failed' }
Write-Host ("      patched in {0:n1}s, size {1}" -f $sw.Elapsed.TotalSeconds, (Get-Item $apkOut).Length)

function Get-DevApk {
    $p = ((& $adb shell 'pm path com.autonavi.amapauto') -join '').Trim() -replace '^package:', ''
    return $p.Trim()
}

if (-not $NoRestart) {
    $devApk = Get-DevApk
    Write-Host "      device apk: $devApk"
    Write-Host '[3/6] push + replace installed apk'
    & $adb shell 'am force-stop com.autonavi.amapauto' | Out-Null
    Start-Sleep -Milliseconds 800
    & $adb push $apkOut /data/local/tmp/test.apk | Out-Null
    & $adb shell ("cat /data/local/tmp/test.apk > " + $devApk + " && chmod 644 " + $devApk + " && md5sum " + $devApk) | ForEach-Object { "      $_" }
    Write-Host '[4/6] start amap'
    & $adb shell 'am start -n com.autonavi.amapauto/com.autonavi.auto.remote.fill.UsbFillActivity' | Out-Null
    Start-Sleep -Seconds 13
}
else {
    Write-Host '[3-4/6] skipped restart'
}

Write-Host '[5/6] ensure cluster preview window'
powershell.exe -NoProfile -ExecutionPolicy Bypass -File (Join-Path $root 'tools\grab-cluster.ps1') -Out "univ-9513\shots\${Name}_pre.png" | Out-Null

if (-not $SkipNav) {
    Write-Host '[5b] start navigation via UI automation'
    & $py (Join-Path $root 'tools\start_nav.py')
    Write-Host "      nav automation exit=$LASTEXITCODE"
}

Write-Host '[6/6] capture main + cluster'
& $adb shell 'screencap -p -d 0 /sdcard/final_main.png'
& $adb pull /sdcard/final_main.png (Join-Path $shots "${Name}_main.png") | Out-Null
powershell.exe -NoProfile -ExecutionPolicy Bypass -File (Join-Path $root 'tools\grab-cluster.ps1') -Out "univ-9513\shots\${Name}_cluster.png" | Out-Null
Write-Host "DONE $Name"
