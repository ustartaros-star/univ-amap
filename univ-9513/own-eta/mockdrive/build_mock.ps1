param(
    [string]$Version = "v4"
)
$ErrorActionPreference = 'Stop'
$here = $PSScriptRoot
$sdk = 'C:\Android\Sdk'
$bt = Join-Path $sdk 'build-tools\36.0.0'
$aapt2 = Join-Path $bt 'aapt2.exe'
$d8 = Join-Path $bt 'd8.bat'
$zipalign = Join-Path $bt 'zipalign.exe'
$apksigner = Join-Path $bt 'apksigner.bat'
$ajar = Join-Path $sdk 'platforms\android-34\android.jar'
$ks = Join-Path $here 'mock.keystore'
$w = Join-Path $here 'build'
$out = Join-Path $here 'out'

foreach ($f in @($aapt2, $d8, $zipalign, $apksigner, $ajar, $ks)) {
    if (-not (Test-Path $f)) { throw "缺少 $f" }
}
if (Test-Path $w) { Remove-Item $w -Recurse -Force }
New-Item -ItemType Directory -Path $w, (Join-Path $w 'classes'), (Join-Path $w 'dex'), $out -Force | Out-Null

Write-Host '>> [1/6] aapt2 link'
& $aapt2 link -o (Join-Path $w 'app.unsigned.apk') -I $ajar --manifest (Join-Path $here 'src\AndroidManifest.xml') --min-sdk-version 28 --target-sdk-version 28
if ($LASTEXITCODE -ne 0) { throw 'aapt2 link failed' }

Write-Host '>> [2/6] javac'
$srcs = Get-ChildItem (Join-Path $here 'src\mockdrive') -Filter '*.java' | ForEach-Object { $_.FullName }
& javac -source 8 -target 8 -nowarn -encoding UTF-8 -bootclasspath $ajar -d (Join-Path $w 'classes') @srcs
if ($LASTEXITCODE -ne 0) { throw 'javac failed' }

Write-Host '>> [3/6] d8'
Push-Location (Join-Path $w 'classes')
try {
    $classes = Get-ChildItem 'com\mockdrive' -Filter '*.class' | ForEach-Object { 'com/mockdrive/' + $_.Name }
    & cmd /c "`"$d8`" --min-api 28 --lib `"$ajar`" --output `"$(Join-Path $w 'dex')`" $($classes -join ' ')"
    if ($LASTEXITCODE -ne 0) { throw 'd8 failed' }
} finally { Pop-Location }

Write-Host '>> [4/6] 注入 classes.dex'
python (Join-Path $here 'tools\inject_dex.py') (Join-Path $w 'app.unsigned.apk') (Join-Path $w 'dex\classes.dex')
if ($LASTEXITCODE -ne 0) { throw 'inject dex failed' }

Write-Host '>> [5/6] zipalign'
& $zipalign -f -p 4 (Join-Path $w 'app.unsigned.apk') (Join-Path $w 'app.aligned.apk')
if ($LASTEXITCODE -ne 0) { throw 'zipalign failed' }

Write-Host '>> [6/6] 签名'
& cmd /c "`"$apksigner`" sign --ks `"$ks`" --ks-pass pass:mock123 --key-pass pass:mock123 --ks-key-alias mock --v1-signing-enabled true --v2-signing-enabled true --v3-signing-enabled true --out `"$(Join-Path $out ('模拟行驶-' + $Version + '.apk'))`" `"$(Join-Path $w 'app.aligned.apk')`""
if ($LASTEXITCODE -ne 0) { throw 'apksigner failed' }

$apk = Join-Path $out ('模拟行驶-' + $Version + '.apk')
Write-Host "DONE -> $apk ($((Get-Item $apk).Length) bytes)"
