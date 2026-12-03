param(
    [Parameter(Mandatory = $true)][int]$TbtMode,
    [Parameter(Mandatory = $true)][string]$Name,
    [switch]$SkipNav
)
$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
$ws = Split-Path -Parent $root
$adb = Join-Path $ws 'scrcpy\adb.exe'
$py = 'E:\Software\python3135\python.exe'
$shots = Join-Path $root 'shots'

# 1. build config json with the requested ViewTbtShowMode on all Large UI configs
$patch = Join-Path $root "work\patch_$Name.json"
$cfg = [ordered]@{
    UiConfigs = [ordered]@{
        UiConfigLargeGuideMode1  = [ordered]@{ ViewTbtShowMode = $TbtMode; IsEtaVisiable = 1; IsCurrentRoadNameVisiable = 1; IsLaneVisiable = 1 }
        UiConfigLargeGuideMode2  = [ordered]@{ ViewTbtShowMode = $TbtMode; IsEtaVisiable = 1; IsCurrentRoadNameVisiable = 1; IsLaneVisiable = 1 }
        UiConfigLargeCruiseMode1 = [ordered]@{ ViewTbtShowMode = $TbtMode; IsEtaVisiable = 1; IsCurrentRoadNameVisiable = 1; IsLaneVisiable = 1 }
        UiConfigLargeCruiseMode2 = [ordered]@{ ViewTbtShowMode = $TbtMode; IsEtaVisiable = 1; IsCurrentRoadNameVisiable = 1; IsLaneVisiable = 1 }
    }
}
$cfg | ConvertTo-Json -Depth 5 | Set-Content -Path $patch -Encoding UTF8
$msOut = Join-Path $root "work\ms_$Name.json"
& $py (Join-Path $root 'tools\edit_ms.py') (Join-Path $root 'apk\assets\res\HmiRes\MultipleScreen.json') $msOut $patch | Out-Null

# 2. push to all override candidates
$paths = @(
    '/data/user/0/com.autonavi.amapauto/app_version/9.5.0.600013/res/HmiRes',
    '/data/user/0/com.autonavi.amapauto/app_version/9.5.0.600013/HmiRes',
    '/data/user/0/com.autonavi.amapauto/app_version/9.5.0.600013',
    '/data/user/0/com.autonavi.amapauto/files/HmiRes',
    '/sdcard/amapauto9/res/HmiRes',
    '/sdcard/amapauto9/HmiRes',
    '/sdcard/amapauto9'
)
$ErrorActionPreference = 'Continue'
foreach ($p in $paths) { & $adb push $msOut "$p/MultipleScreen.json" 2>&1 | Out-Null }
$ErrorActionPreference = 'Stop'

# 3. restart app
& $adb shell 'am force-stop com.autonavi.amapauto' | Out-Null
Start-Sleep -Milliseconds 700
& $adb shell 'am start -n com.autonavi.amapauto/com.autonavi.auto.remote.fill.UsbFillActivity' | Out-Null
Start-Sleep -Seconds 13

# 4. start navigation
if (-not $SkipNav) {
    & $py (Join-Path $root 'tools\nav_start.py') | ForEach-Object { "    $_" }
}

# 5. full mode + captures
& $adb shell 'am broadcast -a AUTONAVI_STANDARD_BROADCAST_RECV -n com.autonavi.amapauto/com.autonavi.amapauto.adapter.internal.AmapAutoBroadcastReceiver --ei KEY_TYPE 10116 --ei EXTSCREEN_OPERATE_TYPE 0 --ei EXTSCREEN_WINDOW_INFO 1001 --ei EXTSCREEN_MODE_INFO 2' | Out-Null
Start-Sleep -Seconds 3
& $adb shell 'screencap -p -d 0 /sdcard/_m.png'
& $adb pull /sdcard/_m.png (Join-Path $shots "${Name}_main.png") | Out-Null
& (Join-Path $root 'tools\grab-cluster.ps1') -Out "univ-9513\shots\${Name}_cluster.png" | Out-Null
Write-Host "DONE $Name (ViewTbtShowMode=$TbtMode)"


