import re
p=r"C:\Deepseek\Nav9.5.0013\univ-9513\strings\libcmb_InstrumentPannelLargePackage.so.txt"
lines=open(p,encoding="latin1").read().split("\n")
xml=[l for l in lines if l.strip().startswith("<") and len(l)>20]
print("xml-ish lines:",len(xml))
for l in xml[:200]: print(l[:400])
