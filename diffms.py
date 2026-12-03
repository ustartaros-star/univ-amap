import zipfile, difflib
a=r"C:\Deepseek\Nav9.5.0013\长安高德-车机版-导向卡TBT2.apk"
b=r"C:\Deepseek\Nav9.5.0013\长安高德-车机版-服务区定位修复.apk"
n="assets/res/HmiRes/MultipleScreen.json"
ta=zipfile.ZipFile(a).read(n).decode("utf-8")
tb=zipfile.ZipFile(b).read(n).decode("utf-8")
open(r"C:\Deepseek\Nav9.5.0013\ms_tbt2.json","w",encoding="utf-8").write(ta)
open(r"C:\Deepseek\Nav9.5.0013\ms_base.json","w",encoding="utf-8").write(tb)
la, lb = ta.split("\n"), tb.split("\n")
for line in difflib.unified_diff(lb, la, fromfile="base", tofile="tbt2", lineterm="", n=2):
    print(line)
