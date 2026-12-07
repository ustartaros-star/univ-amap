# 一键构建：我们的仪表模块 -> 飞屏包（dex 挂钩、重签名）
# 用法： powershell -ExecutionPolicy Bypass -File build_own.ps1 [-Version v274]
param(
    [string]$Version = 'v274',
    [string]$BaseApk = 'E:\360极速浏览器下载\长安UniV飞屏高德9.5.13悬浮 完美锁通道10_空调栏不用管UniV版本请勿下错_sign.apk',
    [string]$Python = 'E:\Software\python3135\python.exe'
)

$ErrorActionPreference = 'Stop'
$own = Split-Path -Parent $MyInvocation.MyCommand.Path
$work = Join-Path $own 'work\feiping'
$build = Join-Path $own 'build'
$out = Join-Path $own 'out'
$javac = 'C:\Android\jdk-21.0.12.1+1\bin\javac.exe'
$java = 'C:\Android\jdk-21.0.12.1+1\bin\java.exe'
$ndkClang = 'C:\Android\Sdk\ndk\28.2.13676358\toolchains\llvm\prebuilt\windows-x86_64\bin\aarch64-linux-android28-clang.cmd'

New-Item -ItemType Directory -Force -Path $build, $out | Out-Null

# 0) 解包（如缺失）
if (-not (Test-Path (Join-Path $work 'AndroidManifest.xml'))) {
    Write-Host '[0/6] apktool decode...'
    & $java -Xmx6g -jar "$own\tools\apktool.jar" d -f -o $work $BaseApk
    if ($LASTEXITCODE -ne 0) { throw 'apktool decode failed' }
}

# 1) 编译我们的 Java
Write-Host '[1/6] javac...'
Remove-Item "$build\classes" -Recurse -Force -ErrorAction SilentlyContinue
New-Item -ItemType Directory -Force -Path "$build\classes" | Out-Null
$srcs = Get-ChildItem "$own\src" -Recurse -Filter '*.java' | ForEach-Object { $_.FullName }
& $javac -source 8 -target 8 -Xlint:-options -nowarn -encoding UTF-8 `
    -classpath "$own\tools\android.jar" -d "$build\classes" @srcs
if ($LASTEXITCODE -ne 0) { throw 'javac failed' }

# 2) d8 -> classes.dex
Write-Host '[2/6] d8...'
Remove-Item "$build\dex" -Recurse -Force -ErrorAction SilentlyContinue
New-Item -ItemType Directory -Force -Path "$build\dex" | Out-Null
$classes = Get-ChildItem "$build\classes" -Recurse -Filter '*.class' | ForEach-Object { $_.FullName }
& $java -cp "$own\tools\d8.jar" com.android.tools.r8.D8 --min-api 21 `
    --lib "$own\tools\android.jar" --output "$build\dex" @classes
if ($LASTEXITCODE -ne 0) { throw 'd8 failed' }

# 3) 往清单里加 provider（幂等）+ oc.c smali 挂钩
Write-Host '[3/6] patch AndroidManifest + smali hook...'
& $Python "$own\tools\patch_manifest.py" (Join-Path $work 'AndroidManifest.xml')
if ($LASTEXITCODE -ne 0) { throw 'patch manifest failed' }
& $Python "$own\tools\patch_oc_hook.py"
if ($LASTEXITCODE -ne 0) { throw 'patch smali hook failed' }
& $Python "$own\tools\patch_lane_hook.py"
if ($LASTEXITCODE -ne 0) { throw 'patch lane hook failed' }
& $Python "$own\tools\patch_lane_driveway.py"
if ($LASTEXITCODE -ne 0) { throw 'patch lane driveway failed' }
& $Python "$own\tools\patch_tmc_hook.py"
if ($LASTEXITCODE -ne 0) { throw 'patch tmc hook failed' }
& $Python "$own\tools\patch_daynight_manifest.py"
if ($LASTEXITCODE -ne 0) { throw 'patch daynight manifest failed' }
& $Python "$own\tools\patch_audio_focus.py"
if ($LASTEXITCODE -ne 0) { throw 'patch audio focus failed' }
& $Python "$own\tools\patch_audio_mixfix.py"
if ($LASTEXITCODE -ne 0) { throw 'patch audio mixfix failed' }
& $Python "$own\tools\patch_veh_audio.py"
if ($LASTEXITCODE -ne 0) { throw 'patch veh audio failed' }

# 3.5) 编译 JNI 钩子库（SAPA 深度数据抓取）
Write-Host '[3.5/6] build JNI hook lib...'
$soOut = Join-Path $work 'lib\arm64-v8a\libdsheta.so'
& $ndkClang -shared -fPIC -O2 -o $soOut (Join-Path $own 'src-jni\dsheta.c') -llog -ldl
if ($LASTEXITCODE -ne 0) { throw 'jni build failed' }

# 4) apktool 回编
Write-Host '[4/6] apktool build...'
$unsigned = Join-Path $out 'feiping_own_unsigned.apk'
& $java -Xmx6g -jar "$own\tools\apktool.jar" b $work -o $unsigned
if ($LASTEXITCODE -ne 0) { throw 'apktool build failed' }

# 5) 把我们的 dex 作为 classes3.dex 拼进 APK
Write-Host '[5/6] splice classes3.dex...'
$withdex = Join-Path $out 'feiping_own_dex.apk'
& $Python "$own\tools\splice_add.py" $unsigned $withdex "$build\dex\classes.dex"
if ($LASTEXITCODE -ne 0) { throw 'splice failed' }
$dex4 = Join-Path $own 'support\classes4.dex'
if (Test-Path $dex4) {
    Write-Host '[5b/6] splice classes4.dex (veh audio SDK)...'
    $withdex2 = Join-Path $out 'feiping_own_dex2.apk'
    & $Python "$own\tools\splice_add.py" $withdex $withdex2 $dex4 classes4.dex
    if ($LASTEXITCODE -ne 0) { throw 'splice classes4 failed' }
    $withdex = $withdex2
}
$aligned = Join-Path $out 'feiping_own_aligned.apk'
& "$own\tools\zipalign.exe" -p -f 4 $withdex $aligned
if ($LASTEXITCODE -ne 0) { throw 'zipalign failed' }

# 6) 签名
Write-Host '[6/6] sign...'
$final = Join-Path $out ("飞屏-ETA自绘-西瓜版改-univ-{0}.apk" -f $Version)
& $java -jar "$own\tools\apksigner.jar" sign `
    --ks "$own\tools\amapfull.jks" --ks-pass pass:amap123456 `
    --key-pass pass:amap123456 --ks-key-alias amap `
    --out $final $aligned
if ($LASTEXITCODE -ne 0) { throw 'sign failed' }
Write-Host "DONE -> $final"
