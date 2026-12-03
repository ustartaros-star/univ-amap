import zipfile, sys, os
apk=r"E:\360极速浏览器下载\长安UniV飞屏高德9.5.13悬浮 完美锁通道10_空调栏不用管UniV版本请勿下错_sign.apk"
out=r"C:\Deepseek\Nav9.5.0013\univ-9513"
z=zipfile.ZipFile(apk)
names=z.namelist()
print("entries:",len(names))
open(os.path.join(out,"entries.txt"),"w",encoding="utf-8").write("\n".join(names))
libs=[n for n in names if n.startswith("lib/")]
print("libs:",len(libs))
for n in libs: print("  ",n, z.getinfo(n).file_size)
assets=[n for n in names if n.startswith("assets/")]
print("assets count:",len(assets))
# extract key config files
keys=[n for n in names if n.lower().endswith(".json") and ("HmiRes" in n or "EngineRes" in n)]
for n in keys:
    print("json:",n,z.getinfo(n).file_size)
