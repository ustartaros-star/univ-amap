param(
    [switch]$Install,
    [string]$Serial = 'emulator-5554'
)
$ErrorActionPreference = 'Stop'
$here = $PSScriptRoot
$sdk = 'C:\Android\Sdk'
$bt = Join-Path $sdk 'build-tools\34.0.0'
$androidJar = Join-Path $sdk 'platforms\android-34\android.jar'
$adb = 'C:\Deepseek\Nav9.5.0013\scrcpy\adb.exe'
$out = Join-Path $here 'out'
$classes = Join-Path $out 'classes'
$dexDir = Join-Path $out 'dex'
$baseApk = Join-Path $out 'base.apk'
$alignedApk = Join-Path $out 'aligned.apk'
$signedApk = Join-Path $out 'CardRelay.apk'
$ks = Join-Path $here 'cardrelay.jks'
$src = Join-Path $here 'src'

New-Item -ItemType Directory -Force -Path $out, $classes, $dexDir | Out-Null
Remove-Item "$classes\*", "$dexDir\*" -Recurse -Force -ErrorAction SilentlyContinue

Write-Host '[1/6] javac'
$javac = Join-Path 'C:\Android\jdk-21.0.12.1+1\bin' 'javac.exe'
$sources = Get-ChildItem (Join-Path $src 'com\dsh\cardrelay') -Filter *.java | ForEach-Object { $_.FullName }
& $javac --release 8 -encoding UTF-8 -nowarn -classpath $androidJar -d $classes @sources
if ($LASTEXITCODE -ne 0) { throw 'javac failed' }

Write-Host '[2/6] d8'
$classFiles = Get-ChildItem $classes -Recurse -Filter *.class | ForEach-Object { $_.FullName }
& (Join-Path $bt 'd8.bat') --release --min-api 26 --lib $androidJar --output $dexDir @classFiles
if ($LASTEXITCODE -ne 0) { throw 'd8 failed' }
if (-not (Test-Path (Join-Path $dexDir 'classes.dex'))) { throw 'classes.dex missing' }

Write-Host '[3/6] aapt2 link'
& (Join-Path $bt 'aapt2.exe') link -o $baseApk -I $androidJar --manifest (Join-Path $here 'AndroidManifest.xml') --min-sdk-version 26 --target-sdk-version 28
if ($LASTEXITCODE -ne 0) { throw 'aapt2 link failed' }

Write-Host '[4/6] add classes.dex'
$py = 'E:\Software\python3135\python.exe'
$pyCode = @"
import shutil, zipfile
src = r'$baseApk'
dst = r'$alignedApk'
shutil.copyfile(src, dst)
with zipfile.ZipFile(dst, 'a', zipfile.ZIP_DEFLATED) as z:
    z.write(r'$(Join-Path $dexDir 'classes.dex')', 'classes.dex')
print('classes.dex added')
"@
$tmpPy = Join-Path $out 'adddex.py'
Set-Content -Path $tmpPy -Value $pyCode -Encoding UTF8
& $py $tmpPy
if ($LASTEXITCODE -ne 0) { throw 'add dex failed' }

Write-Host '[5/6] zipalign + sign'
& (Join-Path $bt 'zipalign.exe') -f 4 $alignedApk $signedApk
if ($LASTEXITCODE -ne 0) { throw 'zipalign failed' }
if (-not (Test-Path $ks)) {
    & (Join-Path 'C:\Android\jdk-21.0.12.1+1\bin' 'keytool.exe') -genkeypair -keystore $ks -alias cardrelay -keyalg RSA -keysize 2048 -validity 10000 -storepass android -keypass android -dname 'CN=CardRelay,OU=dsh,O=dsh,L=NA,ST=NA,C=CN' | Out-Null
}
& (Join-Path $bt 'apksigner.bat') sign --ks $ks --ks-pass pass:android --key-pass pass:android --out "$signedApk.tmp" $signedApk
if ($LASTEXITCODE -ne 0) { throw 'apksigner failed' }
Move-Item -Force "$signedApk.tmp" $signedApk
Write-Host "built: $signedApk"

if ($Install) {
    Write-Host '[6/6] install + permissions'
    & $adb -s $Serial install -r $signedApk
    Start-Sleep -Seconds 1
    & $adb -s $Serial shell appops set com.dsh.cardrelay SYSTEM_ALERT_WINDOW allow
    Write-Host 'installed + SYSTEM_ALERT_WINDOW granted'
}


