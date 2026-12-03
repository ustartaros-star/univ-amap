import re,os
libdir=r"C:\Deepseek\Nav9.5.0013\univ-9513\apk\lib\arm64-v8a"
out=r"C:\Deepseek\Nav9.5.0013\univ-9513\strings"
os.makedirs(out,exist_ok=True)
pat=re.compile(rb"[\x20-\x7e]{3,}")
targets=["libCommon.so","libautonavi.so","libInstrumentPannelLarge.so","libInstrumentPannelSmall.so","libWidget.so","libMainScreen.so","libcmb_Common.so","libcmb_InstrumentPannelLargePackage.so","libcmb_MainPackage.so","libcmb_TbtPackage.so"]
for f in targets:
    p=os.path.join(libdir,f)
    if not os.path.exists(p): continue
    data=open(p,"rb").read()
    s=[m.group(0).decode("latin1") for m in pat.finditer(data)]
    open(os.path.join(out,f+".txt"),"w",encoding="latin1").write("\n".join(s))
    print(f,len(s))
