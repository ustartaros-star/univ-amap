import io
import os

own = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
p = os.path.join(own, 'build_own.ps1')
s = io.open(p, encoding='utf-8-sig', newline='').read()

if 'libdsheta' in s:
    print('build script already patched')
    raise SystemExit(0)

anchor = '$javac = '
idx = s.find(anchor)
assert idx > 0
ins = ("$ndkClang = 'C:\\Android\\Sdk\\ndk\\28.2.13676358\\toolchains\\llvm\\prebuilt\\"
       "windows-x86_64\\bin\\aarch64-linux-android28-clang.cmd'\n")
s = s[:idx] + ins + s[idx:]

anchor2 = '# 4) apktool \u56de\u7f16'
idx2 = s.find(anchor2)
assert idx2 > 0
step = ("# 3.5) \u7f16\u8bd1 JNI \u5e93\uff08\u8def\u53e3\u653e\u5927\u56fe\u5b9e\u65f6\u63a7\u5236\uff09\n"
        "Write-Host '[3.5/6] build JNI lib...'\n"
        "$soOut = Join-Path $work 'lib\\arm64-v8a\\libdsheta.so'\n"
        "& $ndkClang -shared -fPIC -O2 -o $soOut (Join-Path $own 'src-jni\\dsheta.c') -llog -ldl\n"
        "if ($LASTEXITCODE -ne 0) { throw 'jni build failed' }\n\n")
s = s[:idx2] + step + s[idx2:]

io.open(p, 'w', encoding='utf-8-sig', newline='').write(s)
print('build script patched for JNI')
