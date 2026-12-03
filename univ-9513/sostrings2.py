import re,os
libdir=r"C:\Deepseek\Nav9.5.0013\univ-9513\apk\lib\arm64-v8a"
targets=["libcmb_Common.so","libcmb_MainPackage.so","libcmb_TbtPackage.so","libcmb_InstrumentPannelLargePackage.so","libcmb_InstrumentPannelSmallPackage.so","libInstrumentPannelLarge.so","libMainScreen.so","libWidget.so","libneonui_shared.so"]
kw=["guide_card","MultipleScreen","ViewTbtShowMode","IsEtaVisiable","CrossViewStartX","InstrumentPannel","LargeScreenSurface","UiConfig","MapConfig","HmiRes",".json"]
for f in targets:
    p=os.path.join(libdir,f)
    if not os.path.exists(p): print("missing",f); continue
    data=open(p,"rb").read()
    tabs=[m.group(0).decode("latin1") for m in re.finditer(rb"[\x20-\x7e]{4,}",data)]
    hits=[]
    for t in tabs:
        if any(k in t for k in kw):
            hits.append(t)
    print("==",f,os.path.getsize(p),"hits",len(hits))
    seen=set()
    for t in hits:
        if t in seen: continue
        seen.add(t)
        print("   ",t[:220])
