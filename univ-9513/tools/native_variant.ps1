param(
    [Parameter(Mandatory = $true)][string]$Lib,
    [Parameter(Mandatory = $true)][string]$Name,
    [string]$CommonLib = ''
)
$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
$ws = Split-Path -Parent $root
$adb = Join-Path $ws 'scrcpy\adb.exe'
$py = 'E:\Software\python3135\python.exe'
$shots = Join-Path $root 'shots'
$libdir = '/data/app/com.autonavi.amapauto-aQ6DNkOUFP2cm_TNEPhUmg==/lib/arm64'
$msJson = Join-Path $root 'work\ms_test2.json'

Write-Host "[$Name] push lib + config"
& $adb push $Lib /data/local/tmp/libGAdaptor_new.so | Out-Null
& $adb push $msJson /data/local/tmp/MultipleScreen.json | Out-Null
if ($CommonLib) {
    & $adb push $CommonLib /data/local/tmp/libCommon_new.so | Out-Null
    & $adb shell "cp /data/local/tmp/libCommon_new.so $libdir/libCommon.so; chmod 755 $libdir/libCommon.so; md5sum $libdir/libCommon.so"
}
& $adb shell "am force-stop com.autonavi.amapauto"
& $adb shell "cp /data/local/tmp/libGAdaptor_new.so $libdir/libGAdaptor.so; chmod 755 $libdir/libGAdaptor.so; md5sum $libdir/libGAdaptor.so"
& $adb shell "mkdir -p /data/user/0/com.autonavi.amapauto/app_version/9.5.0.600013/res/HmiRes /data/user/0/com.autonavi.amapauto/files/HmiRes /sdcard/amapauto9/res/HmiRes"
& $adb shell "cp /data/local/tmp/MultipleScreen.json /data/user/0/com.autonavi.amapauto/app_version/9.5.0.600013/res/HmiRes/MultipleScreen.json; cp /data/local/tmp/MultipleScreen.json /data/user/0/com.autonavi.amapauto/files/HmiRes/MultipleScreen.json; cp /data/local/tmp/MultipleScreen.json /sdcard/amapauto9/res/HmiRes/MultipleScreen.json; chmod 644 /data/user/0/com.autonavi.amapauto/app_version/9.5.0.600013/res/HmiRes/MultipleScreen.json"

Write-Host "[$Name] restart + navigate"
& $adb shell "am start -n com.autonavi.amapauto/com.autonavi.auto.remote.fill.UsbFillActivity" | Out-Null
Start-Sleep -Seconds 14
& $py (Join-Path $root 'tools\nav_start.py') | ForEach-Object { "    $_" }

& $adb shell "am broadcast -a AUTONAVI_STANDARD_BROADCAST_RECV -n com.autonavi.amapauto/com.autonavi.amapauto.adapter.internal.AmapAutoBroadcastReceiver --ei KEY_TYPE 10116 --ei EXTSCREEN_OPERATE_TYPE 0 --ei EXTSCREEN_WINDOW_INFO 1001 --ei EXTSCREEN_MODE_INFO 2" | Out-Null
& $adb shell "am broadcast -a AUTONAVI_STANDARD_BROADCAST_RECV -n com.autonavi.amapauto/com.autonavi.amapauto.adapter.internal.AmapAutoBroadcastReceiver --ei KEY_TYPE 10105 --ei EXTRA_EXTERNAL_ENGINE_ID 1001 --ez EXTRA_EXTERNAL_CROSS_CONTROL false" | Out-Null
Start-Sleep -Seconds 3

Write-Host "[$Name] capture"
& (Join-Path $root 'tools\record_cluster.ps1') -Out "univ-9513\shots\native_$Name.png" -Seconds 4
& $adb shell "screencap -p -d 0 /sdcard/_nm.png"
& $adb pull /sdcard/_nm.png (Join-Path $shots "native_${Name}_main.png") | Out-Null
Write-Host "[$Name] done"


