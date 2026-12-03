import sys
import zipfile
import os

apk, dex = sys.argv[1], sys.argv[2]
tmp = apk + ".tmp"
src = zipfile.ZipFile(apk, "r")
items = [(i, src.read(i.filename)) for i in src.infolist()]
src.close()
with zipfile.ZipFile(tmp, "w", zipfile.ZIP_DEFLATED) as z:
    for info, data in items:
        if info.filename == "classes.dex":
            continue
        z.writestr(info, data)
    z.write(dex, "classes.dex")
os.replace(tmp, apk)
print("   classes.dex 已注入 (%d bytes)" % os.path.getsize(dex))
