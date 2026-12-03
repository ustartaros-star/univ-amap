import zipfile,os
apk=r"E:\360极速浏览器下载\长安UniV飞屏高德9.5.13悬浮 完美锁通道10_空调栏不用管UniV版本请勿下错_sign.apk"
out=r"C:\Deepseek\Nav9.5.0013\univ-9513\apk"
z=zipfile.ZipFile(apk)
extra=["assets/ProjConfig.json","assets/widget_ui_config.txt","assets/res/dirinfo.txt","assets/package.properties","assets/aimi.properties"]
extra+= [n for n in z.namelist() if n.startswith("assets/res/HmiRes/") and not n.endswith(".wav")]
for n in extra:
    tgt=os.path.join(out,n.replace("/","\\")); os.makedirs(os.path.dirname(tgt),exist_ok=True)
    with z.open(n) as f, open(tgt,"wb") as g: g.write(f.read())
print("done",len(extra))
