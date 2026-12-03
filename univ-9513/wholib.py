import re,os
libdir=r"C:\Deepseek\Nav9.5.0013\univ-9513\apk\lib\arm64-v8a"
keys=["IsEtaVisiable","IsScaleViewVisiable","ViewTbtShowMode","IsLaneVisiable","IsCurrentRoadNameVisiable","IsHomeAndCompanyVisiable","IsSearchVisiable","MultipleScreen","LargeScreenSurface","CrossViewStartX"]
for f in sorted(os.listdir(libdir)):
    if not f.endswith(".so"): continue
    data=open(os.path.join(libdir,f),"rb").read()
    found=[k for k in keys if k.encode() in data]
    if found: print(f,"->",found)
