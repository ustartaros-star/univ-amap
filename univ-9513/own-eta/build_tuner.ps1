param(
    [string]$Version = 'v1',
    [string]$Python = 'E:\Software\python3135\python.exe'
)

$ErrorActionPreference = 'Stop'
$own = Split-Path -Parent $MyInvocation.MyCommand.Path
$tunerDir = Join-Path $own 'tuner'
$build = Join-Path $own 'build\tuner'
$out = Join-Path $own 'out'
$javac = 'C:\Android\jdk-21.0.12.1+1\bin\javac.exe'
$java = 'C:\Android\jdk-21.0.12.1+1\bin\java.exe'
$aapt2 = 'C:\Android\Sdk\build-tools\34.0.0\aapt2.exe'
$androidJar = Join-Path $own 'tools\android.jar'
$d8Jar = Join-Path $own 'tools\d8.jar'
$srcFile = Join-Path $tunerDir 'src\com\dsheta\tuner\MainActivity.java'
$classesDir = Join-Path $build 'classes'
$dexDir = Join-Path $build 'dex'

New-Item -ItemType Directory -Force -Path $classesDir, $dexDir, $out | Out-Null
Remove-Item (Join-Path $classesDir '*') -Recurse -Force -ErrorAction SilentlyContinue
Remove-Item (Join-Path $dexDir '*') -Recurse -Force -ErrorAction SilentlyContinue

Write-Host '[1/5] javac...'
Write-Host "  src = $srcFile"
Write-Host "  exists = $(Test-Path $srcFile)"
$javacArgs = @('-source','8','-target','8','-encoding','UTF-8',
    '-classpath',$androidJar,'-d',$classesDir,$srcFile)
& $javac @javacArgs
if ($LASTEXITCODE -ne 0) { throw 'javac failed' }

Write-Host '[2/5] d8...'
$classFiles = Get-ChildItem $classesDir -Recurse -Filter '*.class' | ForEach-Object { $_.FullName }
Write-Host "  class files: $($classFiles.Count)"
$d8Args = @('-cp',$d8Jar,'com.android.tools.r8.D8','--min-api','21',
    '--lib',$androidJar,'--output',$dexDir) + $classFiles
& $java @d8Args
if ($LASTEXITCODE -ne 0) { throw 'd8 failed' }

Write-Host '[3/5] aapt2 link...'
$base = Join-Path $build 'tuner_base.apk'
$manifest = Join-Path $tunerDir 'AndroidManifest.xml'
& $aapt2 link -o $base -I $androidJar --manifest $manifest
if ($LASTEXITCODE -ne 0) { throw 'aapt2 link failed' }

Write-Host '[4/5] splice classes.dex...'
$withdex = Join-Path $build 'tuner_dex.apk'
& $Python (Join-Path $own 'tools\splice_add.py') $base $withdex (Join-Path $dexDir 'classes.dex') classes.dex
if ($LASTEXITCODE -ne 0) { throw 'splice failed' }
$aligned = Join-Path $build 'tuner_aligned.apk'
& (Join-Path $own 'tools\zipalign.exe') -p -f 4 $withdex $aligned
if ($LASTEXITCODE -ne 0) { throw 'zipalign failed' }

Write-Host '[5/5] sign...'
$final = Join-Path $out ('高德仪表调参-{0}.apk' -f $Version)
& $java -jar (Join-Path $own 'tools\apksigner.jar') sign `
    --ks (Join-Path $own 'tools\amapfull.jks') --ks-pass pass:amap123456 `
    --key-pass pass:amap123456 --ks-key-alias amap `
    --out $final $aligned
if ($LASTEXITCODE -ne 0) { throw 'sign failed' }
Write-Host "DONE -> $final"
