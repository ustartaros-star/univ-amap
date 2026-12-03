import zipfile, os
apk=r"E:\360极速浏览器下载\长安UniV飞屏高德9.5.13悬浮 完美锁通道10_空调栏不用管UniV版本请勿下错_sign.apk"
out=r"C:\Deepseek\Nav9.5.0013\univ-9513\apk"
z=zipfile.ZipFile(apk)
want=[n for n in z.namelist() if n.startswith("assets/res/HmiRes/") or n.startswith("assets/res/EngineRes/bl_data/") or n=="AndroidManifest.xml" or n.startswith("classes") or n.startswith("resources.arsc") or n.endswith(".so")]
for n in want:
    tgt=os.path.join(out,n.replace("/","\\"))
    os.makedirs(os.path.dirname(tgt),exist_ok=True)
    with z.open(n) as f, open(tgt,"wb") as g:
        g.write(f.read())
print("extracted",len(want))
print("dex:",[ (n,z.getinfo(n).file_size) for n in z.namelist() if n.endswith(".dex")])
