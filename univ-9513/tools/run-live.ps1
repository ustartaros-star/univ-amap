param(
    [Parameter(Mandatory = $true)][string]$Name,
    [switch]$SkipNav,
    [int]$WaitSec = 13
)
$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
$ws = Split-Path -Parent $root
$adb = Join-Path $ws 'scrcpy\adb.exe'
$py = 'E:\Software\python3135\python.exe'
$shots = Join-Path $root 'shots'

Write-Host '[1/4] restart amap'
& $adb shell 'am force-stop com.autonavi.amapauto' | Out-Null
Start-Sleep -Milliseconds 800
& $adb shell 'am start -n com.autonavi.amapauto/com.autonavi.auto.remote.fill.UsbFillActivity' | Out-Null
Start-Sleep -Seconds $WaitSec

Write-Host '[2/4] cluster window'
powershell.exe -NoProfile -ExecutionPolicy Bypass -File (Join-Path $root 'tools\grab-cluster.ps1') -Out "univ-9513\shots\${Name}_pre.png" | Out-Null

if (-not $SkipNav) {
    Write-Host '[3/4] ui automation: start navigation'
    & $py (Join-Path $root 'tools\start_nav.py')
    Write-Host "      nav exit=$LASTEXITCODE"
}

Write-Host '[4/4] capture'
& $adb shell 'screencap -p -d 0 /sdcard/final_main.png'
& $adb pull /sdcard/final_main.png (Join-Path $shots "${Name}_main.png") | Out-Null
powershell.exe -NoProfile -ExecutionPolicy Bypass -File (Join-Path $root 'tools\grab-cluster.ps1') -Out "univ-9513\shots\${Name}_cluster.png" | Out-Null
Write-Host "DONE $Name"
