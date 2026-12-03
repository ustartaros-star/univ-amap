"""构建车机音频 SDK 支持 dex（classes4.dex）— 方案A

从原厂 5.0.7 反编译树里提取 `com.incall.serversdk`（SourceMngProxy / ISourceManager /
IAudioFocusChange / SvrMngProxy 等）以及其依赖的少量类，编译成独立 dex，
构建时作为 classes4.dex 拼进 9.5 APK。

用途：让 9.5 内新增的 VehAudioBridge 能通过车机 SDK 注册导航音源，
恢复"音乐共存 + 方向盘调导航音量"的原厂行为（实验，需实车验证）。
"""
import os
import shutil
import subprocess
import sys
import zipfile

HERE = os.path.dirname(os.path.abspath(__file__))
OWN = os.path.dirname(HERE)
JAVA = r'C:\Android\jdk-21.0.12.1+1\bin\java.exe'
APKTOOL = os.path.join(OWN, 'tools', 'apktool.jar')
STOCK = r'C:\Deepseek\Nav9.5.0013\_work\stock_autonavi_smali\smali'
OUT = os.path.join(OWN, 'support')
TMP = os.path.join(HERE, '_veh_sdk_build')

ROOTS = ['com/incall/serversdk', 'com/car']
# 依赖里可能出现的其它 com.incall 包（按需包含）
EXTRA_PKGS = ['com/incall/proxy/binder/service', 'com/incall/utils']


def collect():
    files = {}
    for root in ROOTS:
        base = os.path.join(STOCK, root)
        if not os.path.isdir(base):
            continue
        for dp, dn, fn in os.walk(base):
            for f in fn:
                if f.endswith('.smali'):
                    p = os.path.join(dp, f)
                    rel = os.path.relpath(p, STOCK)
                    files[rel] = p
    return files


def main():
    files = collect()
    print('initial smali files: %d' % len(files))
    # 解析依赖：补全 com/incall、com/car 引用（同树内存在则加入，迭代到稳定）
    changed = True
    rounds = 0
    while changed and rounds < 8:
        changed = False
        rounds += 1
        refs = set()
        for p in list(files.values()):
            try:
                t = open(p, encoding='utf-8', errors='ignore').read()
            except Exception:
                continue
            import re
            for m in re.finditer(r'L((?:com|android)/[A-Za-z0-9_$/]+);', t):
                cls = m.group(1)
                refs.add(cls)
        for cls in refs:
            rel_base = cls + '.smali'
            if rel_base in files:
                continue
            p = os.path.join(STOCK, rel_base.replace('/', os.sep))
            if os.path.exists(p) and (cls.startswith('com/incall') or cls.startswith('com/car')):
                files[rel_base] = p
                changed = True
    print('after deps: %d smali files' % len(files))

    if os.path.isdir(TMP):
        shutil.rmtree(TMP)
    os.makedirs(os.path.join(TMP, 'smali'), exist_ok=True)
    manifest = ('<?xml version="1.0" encoding="utf-8"?>\n'
                '<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="com.incall.sdkhelper">\n'
                '  <application android:label="sdkhelper"/>\n</manifest>\n')
    open(os.path.join(TMP, 'AndroidManifest.xml'), 'w', encoding='utf-8').write(manifest)
    apktool_yml = '''!!brut.androlib.meta.MetaInfo
apkFileName: sdk.apk
compressionType: false
doNotCompress:
- resources.arsc
isFrameworkApk: false
packageInfo:
  forcedPackageId: '127'
  renameManifestPackage: null
sdkInfo:
  minSdkVersion: '21'
  targetSdkVersion: '24'
sharedLibrary: false
sparseResources: false
usesFramework:
  ids:
  - 1
  tag: null
version: 2.11.1
versionInfo:
  versionCode: '1'
  versionName: '1.0'
'''
    open(os.path.join(TMP, 'apktool.yml'), 'w', encoding='utf-8').write(apktool_yml)
    for rel, src in files.items():
        dst = os.path.join(TMP, 'smali', rel.replace('/', os.sep))
        os.makedirs(os.path.dirname(dst), exist_ok=True)
        shutil.copyfile(src, dst)

    apk = os.path.join(TMP, 'sdk_unsigned.apk')
    r = subprocess.run([JAVA, '-Xmx4g', '-jar', APKTOOL, 'b', TMP, '-o', apk],
                       capture_output=True, text=True, encoding='utf-8', errors='replace')
    if r.returncode != 0:
        print(r.stdout[-3000:])
        print(r.stderr[-3000:])
        sys.exit('apktool build failed')
    os.makedirs(OUT, exist_ok=True)
    dst_dex = os.path.join(OUT, 'classes4.dex')
    with zipfile.ZipFile(apk) as z:
        names = [n for n in z.namelist() if n.endswith('.dex')]
        if not names:
            sys.exit('no dex in built apk')
        data = z.read(names[0])
        for n in names[1:]:
            sys.exit('unexpected multiple dex: %s' % names)
    open(dst_dex, 'wb').write(data)
    print('classes4.dex -> %s (%d bytes), smali files=%d' % (dst_dex, len(data), len(files)))


if __name__ == '__main__':
    main()
