import re,os,glob
libdir=r"C:\Deepseek\Nav9.5.0013\univ-9513\apk\lib\arm64-v8a"
kw=["guide_card","guidecard","MultipleScreen","CrossView","ViewTbt","IsEta","InstrumentPannel","LargeScreenSurface","UiConfig","MapConfig","Tbt","TBT"]
for f in sorted(os.listdir(libdir)):
    p=os.path.join(libdir,f)
    if not f.endswith(".so"): continue
    data=open(p,"rb").read()
    tabs=[m.group(0).decode("latin1") for m in re.finditer(rb"[\x20-\x7e]{5,}",data)]
    hits=[t for t in tabs if any(k in t for k in kw)]
    if hits:
        print("==",f,len(data),"hits",len(hits))
        seen=set()
        for t in hits:
            if t in seen: continue
            seen.add(t)
            print("   ",t[:200])
